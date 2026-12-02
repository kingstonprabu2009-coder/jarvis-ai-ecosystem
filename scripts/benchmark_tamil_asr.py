#!/usr/bin/env python3
"""Compare Sherpa Tamil recognizers on Piper-generated synthetic audio only.

The WAVs are deliberately synthetic and are not evidence of real-microphone accuracy.
"""
from __future__ import annotations
import argparse, json, re, statistics, time, unicodedata, wave
from collections import Counter
from importlib.metadata import version
from pathlib import Path
import numpy as np
import sherpa_onnx
from piper import PiperVoice
from sherpa_release_compat import release_recognizer_if_supported


def normalize(text: str) -> list[str]:
    text = unicodedata.normalize("NFC", text).lower()
    text = re.sub(r"<(?:ta|hi|te|ur)>", " ", text)
    text = re.sub(r"[^\w\u0B80-\u0BFF]+", " ", text, flags=re.UNICODE)
    return [x for x in text.split() if x]


def edit_distance(a: list[str], b: list[str]) -> int:
    prev = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        cur = [i]
        for j, y in enumerate(b, 1):
            cur.append(min(cur[-1] + 1, prev[j] + 1, prev[j - 1] + (x != y)))
        prev = cur
    return prev[-1]


def wer(rows: list[dict], hypotheses: list[str]) -> dict:
    totals = {"errors": 0, "words": 0}
    categories: dict[str, dict[str, int]] = {}
    for row, hyp in zip(rows, hypotheses):
        ref = normalize(row["expected"])
        got = normalize(hyp)
        errors = edit_distance(ref, got)
        totals["errors"] += errors
        totals["words"] += len(ref)
        bucket = categories.setdefault(row["category"], {"errors": 0, "words": 0})
        bucket["errors"] += errors
        bucket["words"] += len(ref)
    return {
        "wer_percent": round(100 * totals["errors"] / max(1, totals["words"]), 2),
        "word_errors": totals["errors"],
        "reference_words": totals["words"],
        "by_category": {
            key: {
                "wer_percent": round(100 * value["errors"] / max(1, value["words"]), 2),
                "word_errors": value["errors"],
                "reference_words": value["words"],
            }
            for key, value in sorted(categories.items())
        },
    }


def read_wav(path: Path) -> np.ndarray:
    with wave.open(str(path), "rb") as wf:
        channels, width, rate = wf.getnchannels(), wf.getsampwidth(), wf.getframerate()
        if channels != 1 or width != 2:
            raise RuntimeError(f"Expected mono PCM16 WAV, got channels={channels}, width={width}")
        raw = wf.readframes(wf.getnframes())
    samples = np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768.0
    if rate != 16000:
        new_len = max(1, round(len(samples) * 16000 / rate))
        samples = np.interp(np.linspace(0, len(samples) - 1, new_len), np.arange(len(samples)), samples).astype(np.float32)
    return samples


def make_hotwords(lexicon_path: Path, tokens_path: Path, out_path: Path) -> int:
    data = json.loads(lexicon_path.read_text(encoding="utf-8"))
    phrases: list[str] = []
    phrases.extend(x.get("word", "") for x in data.get("wake_words", []))
    phrases.extend(row.get("correct", "") for row in data.get("corrections", []))
    phrases.extend(row.get("tamil", "") for row in data.get("app_names", []))
    phrases.extend(row.get("tamil", "") for row in data.get("thunglish_words", [])[:32])
    phrases.extend(row.get("tamil", "") for row in data.get("english_pronunciations", [])[:16])
    phrases.append("கேக்குதா")
    phrases = list(dict.fromkeys(
        x.strip() for x in phrases if x and x.strip() and any("\u0B80" <= c <= "\u0BFF" for c in x)
    ))[:120]
    encoded = sherpa_onnx.text2token(phrases, tokens=str(tokens_path), tokens_type="cjkchar")
    valid = []
    for phrase, pieces in zip(phrases, encoded):
        pieces = [str(x) for x in pieces if str(x)]
        if pieces and "<unk>" not in pieces:
            valid.append(" ".join(pieces))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text("\n".join(valid) + "\n", encoding="utf-8")
    return len(valid)


def run_online(name: str, model_dir: Path, rows: list[dict], audio: list[np.ndarray],
               hotwords_file: Path | None = None, model_type: str = "") -> dict:
    kwargs = dict(
        tokens=str(model_dir / "tokens.txt"),
        encoder=str(model_dir / "encoder.int8.onnx"),
        decoder=str(model_dir / "decoder.int8.onnx"),
        joiner=str(model_dir / ("joiner-ta.int8.onnx" if (model_dir / "joiner-ta.int8.onnx").exists() else "joiner.int8.onnx")),
        num_threads=1, sample_rate=16000, feature_dim=80,
        model_type=model_type, enable_endpoint_detection=True,
        decoding_method="modified_beam_search" if hotwords_file else "greedy_search",
        max_active_paths=4,
    )
    if hotwords_file:
        kwargs.update(hotwords_file=str(hotwords_file), hotwords_score=1.5, modeling_unit="cjkchar")
    started_load = time.perf_counter()
    recognizer = sherpa_onnx.OnlineRecognizer.from_transducer(**kwargs)
    load_ms = (time.perf_counter() - started_load) * 1000
    hypotheses, first_partials, decode_times, rtfs = [], [], [], []
    try:
        # One warm-up is excluded from the reported corpus distribution.
        warm = recognizer.create_stream()
        warm.accept_waveform(16000, np.zeros(16000, dtype=np.float32))
        warm.input_finished()
        while recognizer.is_ready(warm): recognizer.decode_stream(warm)
        for samples in audio:
            stream = recognizer.create_stream()
            started = time.perf_counter()
            first_partial = None
            for offset in range(0, len(samples), 320):
                stream.accept_waveform(16000, samples[offset:offset + 320])
                while recognizer.is_ready(stream):
                    recognizer.decode_stream(stream)
                    current = recognizer.get_result_all(stream).text.strip()
                    if current and first_partial is None:
                        first_partial = (time.perf_counter() - started) * 1000
            stream.accept_waveform(16000, np.zeros(10560, dtype=np.float32))
            stream.input_finished()
            while recognizer.is_ready(stream): recognizer.decode_stream(stream)
            elapsed = (time.perf_counter() - started) * 1000
            hypotheses.append(recognizer.get_result_all(stream).text.strip())
            first_partials.append(first_partial if first_partial is not None else elapsed)
            decode_times.append(elapsed)
            rtfs.append(elapsed / max(1.0, len(samples) / 16000 * 1000))
        return {
            "name": name, "kind": "streaming", "load_ms": round(load_ms, 2),
            "wer": wer(rows, hypotheses),
            "latency_ms": {
                "first_partial_p50": round(statistics.median(first_partials), 2),
                "first_partial_p95": round(float(np.percentile(first_partials, 95)), 2),
                "decode_p50": round(statistics.median(decode_times), 2),
                "decode_p95": round(float(np.percentile(decode_times, 95)), 2),
                "rtf_p50": round(statistics.median(rtfs), 4),
            },
            "hypotheses": hypotheses,
            "utterance_results": [
                {"id": row["id"], "category": row["category"], "expected": row["expected"], "hypothesis": hyp}
                for row, hyp in zip(rows, hypotheses)
            ],
        }
    finally:
        release_recognizer_if_supported(recognizer)


def run_ctc(name: str, model_dir: Path, rows: list[dict], audio: list[np.ndarray]) -> dict:
    started_load = time.perf_counter()
    recognizer = sherpa_onnx.OfflineRecognizer.from_nemo_ctc(
        model=str(model_dir / "model.int8.onnx"), tokens=str(model_dir / "tokens.txt"), num_threads=1
    )
    load_ms = (time.perf_counter() - started_load) * 1000
    hypotheses, decode_times = [], []
    try:
        for samples in audio:
            stream = recognizer.create_stream()
            stream.accept_waveform(16000, samples)
            started = time.perf_counter()
            recognizer.decode_stream(stream)
            decode_times.append((time.perf_counter() - started) * 1000)
            hypotheses.append(stream.result.text.strip())
        return {
            "name": name, "kind": "offline CTC", "load_ms": round(load_ms, 2),
            "wer": wer(rows, hypotheses),
            "latency_ms": {
                "first_partial_p50": None, "first_partial_p95": None,
                "decode_p50": round(statistics.median(decode_times), 2),
                "decode_p95": round(float(np.percentile(decode_times, 95)), 2),
                "rtf_p50": None,
            },
            "hypotheses": hypotheses,
            "utterance_results": [
                {"id": row["id"], "category": row["category"], "expected": row["expected"], "hypothesis": hyp}
                for row, hyp in zip(rows, hypotheses)
            ],
        }
    finally:
        release_recognizer_if_supported(recognizer)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", type=Path, required=True)
    parser.add_argument("--voice", type=Path, required=True)
    parser.add_argument("--voice-config", type=Path, required=True)
    parser.add_argument("--current-model", type=Path, required=True)
    parser.add_argument("--indic-lekhan", type=Path, required=True)
    parser.add_argument("--indicconformer", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    corpus = json.loads(args.corpus.read_text(encoding="utf-8"))
    rows = corpus["items"]
    counts = Counter(row.get("category") for row in rows)
    required_counts = {"tamil": 60, "thunglish": 20, "app_name_command": 25}
    if corpus.get("label") != "SYNTHETIC_ONLY" or counts != required_counts:
        raise SystemExit(f"Refusing to run: expected SYNTHETIC_ONLY counts {required_counts}, got {dict(counts)}")
    if not any(row.get("expected") == "கேக்குதா?" for row in rows):
        raise SystemExit("The exact correct phrase 'கேக்குதா?' must remain in the corpus")
    if not all(row.get("expected_command") for row in rows if row.get("category") == "app_name_command"):
        raise SystemExit("Every app-name command needs a canonical expected_command")
    args.out.mkdir(parents=True, exist_ok=True)
    audio_dir = args.out / "audio"
    audio_dir.mkdir(exist_ok=True)
    voice = PiperVoice.load(str(args.voice), config_path=str(args.voice_config))
    audio = []
    for row in rows:
        wav_path = audio_dir / f"{row['id']}.wav"
        with wave.open(str(wav_path), "wb") as wf:
            voice.synthesize_wav(row["speech_text"], wf)
        audio.append(read_wav(wav_path))
    hotwords_path = args.out / "hotwords-cjkchar.txt"
    hotword_count = make_hotwords(args.corpus.parent.parent.parent / "app" / "src" / "main" / "assets" / "voice_lexicon.json", args.current_model / "tokens.txt", hotwords_path)
    results = []
    results.append(run_online("Tiny Malaysian streaming 320ms · greedy (current app model)", args.current_model, rows, audio, model_type="zipformer2"))
    results.append(run_online("Tiny Malaysian streaming 320ms · CJK hotword boost 1.5", args.current_model, rows, audio, hotwords_path, model_type="zipformer2"))
    results.append(run_online("Indic-Lekhan Tamil joiner streaming 320ms · greedy", args.indic_lekhan, rows, audio, model_type=""))
    results.append(run_ctc("IndicConformer Tamil INT8 · offline CTC", args.indicconformer, rows, audio))
    report = {
        "label": "SYNTHETIC_ONLY_NOT_REAL_VOICE_ACCURACY",
        "voice": "Piper Rasa Male Medium (ta_IN-rasa_male-medium)",
        "sample_rate_hz": 16000,
        "corpus_counts": corpus.get("counts", {}),
        "total_utterances": len(rows),
        "hotword_entries_encoded": hotword_count,
        "hotword_score": 1.5,
        "runtime_versions": {"sherpa_onnx": version("sherpa-onnx"), "piper_tts": version("piper-tts"), "numpy": np.__version__},
        "latency_note": "CI x86_64 CPU processing time, one thread; streaming audio is fed in 20 ms chunks without real-time sleeps. Not phone latency.",
        "models": results,
    }
    # Keep detailed per-utterance hypotheses for auditing; generated audio is synthetic.
    (args.out / "report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    lines = ["# JARVIS Tamil ASR benchmark", "", "**SYNTHETIC AUDIO ONLY — this cannot establish real-microphone accuracy.**", "", f"Voice: {report['voice']}", f"Utterances: {len(rows)} ({corpus.get('counts', {})})", f"Hotword phrases encoded: {hotword_count} (score 1.5)", "", "| Model / mode | Kind | WER | Tamil WER | Tanglish WER | App-name WER | First partial p50 ms | Decode p50/p95 ms | RTF p50 |", "|---|---|---:|---:|---:|---:|---:|---:|---:|"]
    for item in results:
        cats = item["wer"]["by_category"]
        tamil_wer = cats.get("tamil", {}).get("wer_percent", "—")
        th_wer = cats.get("thunglish", {}).get("wer_percent", "—")
        app_wer = cats.get("app_name_command", {}).get("wer_percent", "—")
        lat = item["latency_ms"]
        first = lat["first_partial_p50"] if lat["first_partial_p50"] is not None else "n/a"
        rtf = lat["rtf_p50"] if lat["rtf_p50"] is not None else "n/a"
        lines.append(f"| {item['name']} | {item['kind']} | {item['wer']['wer_percent']}% | {tamil_wer}% | {th_wer}% | {app_wer}% | {first} | {lat['decode_p50']}/{lat['decode_p95']} | {rtf} |")
    lines += ["", "Latency is CI-runner processing latency, not phone latency. Model loading is recorded separately in `report.json`.", "All generated WAVs are synthetic Piper Rasa Male audio and are included for reproducibility."]
    (args.out / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print((args.out / "report.md").read_text(encoding="utf-8"))

if __name__ == "__main__":
    main()
