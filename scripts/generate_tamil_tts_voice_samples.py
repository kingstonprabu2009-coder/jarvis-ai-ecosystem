#!/usr/bin/env python3
"""CPU-only synthetic Tamil/Tanglish voice comparison. Does not touch app assets."""
from __future__ import annotations
import argparse, csv, json, os, sys, time, wave
from pathlib import Path
import numpy as np
import soundfile as sf
from scipy.signal import resample_poly

SAMPLES = [
    ("ta", "உனக்கு"),
    ("ta", "கேக்குதா?"),
    ("ta", "யூடியூப் ஓபன் பண்ணட்டுமா?"),
    ("ta", "ஆச்சு."),
    ("ta", "முடியல."),
    ("ta", "நான் இப்போ கேட்கிறேன்."),
    ("ta", "இன்னும் கொஞ்சம் காத்திரு."),
    ("ta", "சரி, தொடங்கலாம்."),
    ("ta", "இதை மீண்டும் சொல்லவா?"),
    ("ta", "உங்க குரல் தெளிவா கேட்குது."),
    ("mixed", "YouTube open pannitten"),
    ("mixed", "WhatsApp message anuppattuma?"),
    ("mixed", "CapCut-la video edit pannalama?"),
    ("mixed", "File save aagiduchu."),
    ("mixed", "Konjam wait pannunga, update panren."),
]


def to_16k(audio, sample_rate):
    audio = np.asarray(audio, dtype=np.float32).squeeze()
    if audio.ndim > 1:
        audio = audio.mean(axis=-1)
    if sample_rate != 16000:
        from math import gcd
        g = gcd(int(sample_rate), 16000)
        audio = resample_poly(audio, 16000 // g, int(sample_rate) // g).astype(np.float32)
    return np.clip(audio, -1.0, 1.0)


def write_wav(path, audio, sample_rate):
    sf.write(str(path), to_16k(audio, sample_rate), 16000, subtype="PCM_16", format="WAV")


def model_weight_bytes(path):
    root = Path(path)
    onnx = [p for p in root.rglob("*.onnx") if p.is_file()]
    safe = [p for p in root.rglob("*.safetensors") if p.is_file()]
    binary = [p for p in root.rglob("*.bin") if p.is_file()]
    # Prefer safetensors over duplicate PyTorch serialization; include ONNX vocoder graphs.
    selected = safe + onnx if safe else binary + onnx if binary else onnx
    return sum(p.stat().st_size for p in selected)


def run_voice(out, name, model_size, license_name, phone_server, synth, model_rate=16000):
    rows, total_seconds, total_audio = [], 0.0, 0.0
    for i, (kind, text) in enumerate(SAMPLES, 1):
        target = out / f"voice_{name}_{i:02d}.wav"
        try:
            start = time.perf_counter()
            audio, sr = synth(text)
            elapsed = time.perf_counter() - start
            audio16 = to_16k(audio, sr or model_rate)
            write_wav(target, audio16, 16000)
            duration = len(audio16) / 16000.0
            total_seconds += elapsed
            total_audio += duration
            rows.append({"voice": name, "n": i, "kind": kind, "text": text,
                         "file": target.name, "synthesis_seconds": round(elapsed, 4),
                         "audio_seconds": round(duration, 4), "rtf": round(elapsed / duration, 4) if duration else None,
                         "bytes": target.stat().st_size, "status": "PASS"})
        except Exception as exc:
            rows.append({"voice": name, "n": i, "kind": kind, "text": text,
                         "file": target.name, "synthesis_seconds": None, "audio_seconds": None,
                         "rtf": None, "bytes": 0, "status": f"UNFINISHED: {type(exc).__name__}: {str(exc)[:240]}"})
    passed = sum(1 for r in rows if r["status"] == "PASS")
    status = "PASS" if passed == len(SAMPLES) else "UNFINISHED"
    return rows, {"voice": name, "license": license_name, "model_size_mb": round(model_size / 1_000_000, 2),
                  "rtf_total": round(total_seconds / total_audio, 4) if total_audio else None,
                  "phone_server": phone_server, "samples_passed": passed, "samples_expected": len(SAMPLES),
                  "status": status, "reason": "" if status == "PASS" else next(r["status"] for r in rows if r["status"] != "PASS")}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--voice-model", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--kuyil-source", type=Path, required=True)
    args = ap.parse_args()
    out = args.out
    out.mkdir(parents=True, exist_ok=True)
    os.environ.setdefault("OMP_NUM_THREADS", "1")
    os.environ.setdefault("OPENBLAS_NUM_THREADS", "1")
    rows, reports = [], []

    # Piper Rasa Male: existing CC-BY-4.0 Tamil ONNX voice.
    try:
        from piper import PiperVoice
        voice = PiperVoice.load(str(args.voice_model))
        def piper_synth(text):
            import tempfile
            with tempfile.NamedTemporaryFile(suffix=".wav") as tmp:
                with wave.open(tmp.name, "wb") as wf:
                    voice.synthesize_wav(text, wf)
                audio, sr = sf.read(tmp.name, dtype="float32")
            return audio, sr
        r, m = run_voice(out, "piper_rasa_male", args.voice_model.stat().st_size,
                         "CC-BY-4.0; attribution required", "Phone-capable ONNX; Android test still required", piper_synth)
        rows += r; reports.append(m)
    except Exception as exc:
        reports.append({"voice":"piper_rasa_male","status":"UNFINISHED","reason":f"{type(exc).__name__}: {str(exc)[:240]}"})

    # MMS Tamil VITS: non-commercial license; same raw text is passed unchanged.
    try:
        import torch
        from transformers import AutoTokenizer, VitsModel
        torch.set_num_threads(1)
        from huggingface_hub import snapshot_download
        mms_folder = Path(snapshot_download("facebook/mms-tts-tam", revision="e9cf59dae34f0f51e3b1842876a658e4516f9fe4"))
        tokenizer = AutoTokenizer.from_pretrained(str(mms_folder))
        model = VitsModel.from_pretrained(str(mms_folder)).to("cpu").eval()
        def mms_synth(text):
            inputs = tokenizer(text, return_tensors="pt")
            with torch.no_grad():
                audio = model(**inputs).waveform[0].cpu().numpy()
            return audio, int(model.config.sampling_rate)
        mms_size = model_weight_bytes(mms_folder)
        r, m = run_voice(out, "mms_tamil", mms_size,
                         "CC-BY-NC-4.0; NON-COMMERCIAL ONLY", f"Server recommended; {mms_size/1_000_000:.2f} MB PyTorch model; Android not verified", mms_synth)
        rows += r; reports.append(m)
        del model
    except Exception as exc:
        reports.append({"voice":"mms_tamil","status":"UNFINISHED","reason":f"{type(exc).__name__}: {str(exc)[:240]}"})

    # Kuyil 1.4M: released CC-BY-4.0 checkpoint; hybrid PyTorch/ONNX CPU.
    try:
        import torch
        torch.set_num_threads(1)
        sys.path.insert(0, str(args.kuyil_source))
        from synth import load
        from huggingface_hub import snapshot_download
        ckpt = Path(snapshot_download("zhagaramlabs/kuyil-1.4m", revision="5cd2575a00f5470185b17f7abaaf139eed361596"))
        speak, voices = load(str(ckpt))
        speaker = "female" if "female" in voices else voices[0]
        def kuyil_synth(text):
            return speak(text, speaker), 16000
        r, m = run_voice(out, "kuyil_14m_female", model_weight_bytes(ckpt),
                         "CC-BY-4.0; attribution required; upstream dataset resale clause needs review", "CPU RTF published; Android port/runtime not verified", kuyil_synth)
        rows += r; reports.append(m)
    except Exception as exc:
        reports.append({"voice":"kuyil_14m_female","status":"UNFINISHED","reason":f"{type(exc).__name__}: {str(exc)[:240]}"})

    reports.append({"voice":"indic_parler_tts","license":"Apache-2.0 (model card); gated access conditions apply",
                    "model_size_mb":"not retrievable without accepting gated access",
                    "rtf_total":"UNFINISHED", "phone_server":"Server/GPU likely; 937.8M parameters; no phone proof",
                    "samples_passed":0,"samples_expected":15,"status":"UNFINISHED",
                    "reason":"Hugging Face requires an authenticated user to accept model access conditions; no account terms or credentials were used."})
    reports.append({"voice":"ai4bharat_indic_tts_legacy","license":"Repository code MIT; checkpoint redistribution license not clearly stated",
                    "model_size_mb":"not verified; published comparison reports 65.6M parameters, not MB",
                    "rtf_total":"UNFINISHED", "phone_server":"Server recommended; FastPitch + HiFi-GAN; Android runtime not verified",
                    "samples_passed":0,"samples_expected":15,"status":"UNFINISHED",
                    "reason":"The linked checkpoint release does not provide a clearly verifiable model-weight license for app embedding and redistribution; weights were not downloaded or synthesized."})

    with (out / "voice_samples.csv").open("w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=["voice","n","kind","text","file","synthesis_seconds","audio_seconds","rtf","bytes","status"])
        w.writeheader(); w.writerows(rows)
    (out / "voice_candidate_report.json").write_text(json.dumps({"synthetic_only":True,"sample_rate_hz":16000,"sentences":SAMPLES,"voices":reports,"note":"RTF = CPU synthesis wall time / generated audio duration; model load excluded; CI x86 CPU. PyTorch/Kuyil set to one thread; Piper uses Piper runtime defaults. Not phone latency."}, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    total_bytes = sum(p.stat().st_size for p in out.glob("voice_*.wav"))
    lines = ["# Tamil TTS voice approval samples", "", "SYNTHETIC TEXT ONLY. Same 10 Tamil + 5 mixed Tamil/English strings were passed to each model unchanged.", "Audio: 16 kHz mono PCM16 WAV. RTF is CI x86 CPU synthesis wall time divided by audio duration; PyTorch/Kuyil use one thread, Piper uses its runtime defaults; model loading excluded. This is not phone latency or a quality score.", "", "| Voice | License | Model MB | RTF | Phone/server | Samples | Status |", "|---|---|---:|---:|---|---:|---|"]
    for m in reports:
        lines.append(f"| {m.get('voice')} | {m.get('license','—')} | {m.get('model_size_mb','—')} | {m.get('rtf_total','n/a')} | {m.get('phone_server','—')} | {m.get('samples_passed',0)}/{m.get('samples_expected',15)} | {m.get('status')} |")
        if m.get("reason"): lines.append(f"\nUNFINISHED {m.get('voice')}: {m['reason']}\n")
    lines += ["", f"WAV count: {len(list(out.glob('voice_*.wav')))}; total WAV size: {total_bytes} bytes ({total_bytes/1_000_000:.2f} MB). Limit: 20 MB.", "", "AI4Bharat Indic-TTS legacy and Indic Parler-TTS are both UNFINISHED; exact reasons are listed in the table. No gated access terms were accepted, no credentials were used, and no unverified checkpoint weights were downloaded."]
    (out / "voice_candidate_report.md").write_text("\n".join(lines)+"\n", encoding="utf-8")
    (out / "voice_sample_texts.txt").write_text("\n".join(f"{i:02d}. [{kind}] {text}" for i, (kind, text) in enumerate(SAMPLES, 1))+"\n", encoding="utf-8")
    print((out / "voice_candidate_report.md").read_text(encoding="utf-8"))
    if total_bytes >= 20_000_000:
        raise SystemExit(f"WAV size limit exceeded: {total_bytes} bytes")
    if not any(m.get("samples_passed",0) == 15 for m in reports):
        raise SystemExit("No candidate completed all 15 WAV samples")

if __name__ == "__main__":
    main()
