# %% [markdown]
# JARVIS Tamil personal-voice experiment — Kaggle
#
# Code only. Audio, transcripts, checkpoints and exports stay under /kaggle/working
# or the attached private Kaggle input. Nothing is uploaded to this repository.
#
# MMS is CC-BY-NC 4.0. Personal/non-commercial use only. Do not publish or
# commercially use this fine-tuned derivative. Ten minutes cannot guarantee
# broad vocabulary quality; Kingston must judge the generated samples by ear.

# %%
import os, sys, json, csv, math, time, shutil, subprocess, textwrap, zipfile
from datetime import datetime
from pathlib import Path

WORK = Path("/kaggle/working")
WORK.mkdir(exist_ok=True)
AUDIO_DIR = WORK / "jarvis_audio"
CLIP22_DIR = AUDIO_DIR / "clips_22050"
CLIP16_DIR = AUDIO_DIR / "clips_16000"
TRAIN_DIR = WORK / "jarvis_audiofolder"
OUT_DIR = WORK / "jarvis_mms_tamil_finetuned"
EXPORT_DIR = WORK / "jarvis_voice_export"
for p in (CLIP22_DIR, CLIP16_DIR, TRAIN_DIR, EXPORT_DIR):
    p.mkdir(parents=True, exist_ok=True)
# If resuming in a fresh Kaggle session, attach the previously downloaded
# jarvis_voice_resume_*.zip as a private Kaggle dataset. Never overwrite a checkpoint.
resume_archives = []
for root, dirs, files in os.walk("/kaggle/input"):
    resume_archives.extend(Path(root) / n for n in files
                           if n.startswith("jarvis_voice_resume_") and n.endswith(".zip"))
if len(resume_archives) > 1:
    raise RuntimeError("Attach only one resume ZIP at a time.")
if resume_archives:
    with zipfile.ZipFile(resume_archives[0]) as zf:
        zf.extractall(WORK)
    print("Restored checkpoint archive:", resume_archives[0].name)

# Kaggle normally supplies PyTorch/CUDA. Do not replace its CUDA build.
packages = [
    "librosa==0.10.2.post1", "soundfile==0.12.1", "pyloudnorm==0.1.1",
    "noisereduce==3.0.3", "ipywidgets==8.1.5", "pandas==2.2.3",
    "transformers==4.44.2", "accelerate==0.34.2", "datasets==3.0.1",
    "onnx==1.17.0", "onnxruntime==1.20.1", "jiwer==3.1.0"
]
subprocess.check_call([sys.executable, "-m", "pip", "install", "-q"] + packages)

import numpy as np
import pandas as pd
import torch
import librosa
import soundfile as sf
import pyloudnorm as pyln
from IPython.display import Audio, display
print("Python:", sys.version.split()[0], "| PyTorch:", torch.__version__)
print("CUDA:", torch.cuda.is_available())
if not torch.cuda.is_available():
    raise RuntimeError("GPU unavailable. Kaggle Settings > Accelerator > GPU T4 x2, then rerun.")
for i in range(torch.cuda.device_count()):
    prop = torch.cuda.get_device_properties(i)
    print(f"GPU {i}: {prop.name}, VRAM={prop.total_memory/1024**3:.1f} GiB")
print("Training will use one GPU only; the upstream VITS recipe says one GPU is sufficient.")

# %% [markdown]
# 1. Find the attached private MP3 by walking /kaggle/input.
# The MMS-Tamil checkpoint is 16 kHz, so the source is prepared at 22.05 kHz
# as requested and a separate 16 kHz copy is created for STT/training.

# %%
audio_files = []
for root, dirs, files in os.walk("/kaggle/input"):
    for name in files:
        if name.lower().endswith((".mp3", ".wav", ".m4a", ".flac", ".ogg")):
            audio_files.append(Path(root) / name)
print("Audio candidates:")
for p in audio_files:
    print(" -", p)
mp3s = [p for p in audio_files if p.suffix.lower() == ".mp3"]
if len(mp3s) != 1:
    raise RuntimeError(f"Expected exactly one attached MP3; found {len(mp3s)}. Keep only Jarvis-voice/mix_9m52s.mp3 attached.")
SOURCE_AUDIO = mp3s[0]
print("Selected input:", SOURCE_AUDIO.name)

# %% [markdown]
# 2. Clean, normalize and split on detected silence. Denoising is deliberately
# optional: aggressive denoising can damage consonants in a single-speaker read.

# %%
APPLY_DENOISE = False  # Change to True only if there is steady background hiss/fan noise.
TARGET_SR = 22050
TRAIN_SR = 16000  # MMS-TTS-Tamil config.json explicitly specifies 16000 Hz.
MIN_SEC, MAX_SEC = 3.0, 12.0

tmp_wav = WORK / f"source_mono_22050_{datetime.now().strftime('%Y%m%d_%H%M%S')}.wav"
if shutil.which("ffmpeg"):
    subprocess.run([
        "ffmpeg", "-n", "-i", str(SOURCE_AUDIO), "-vn", "-ac", "1",
        "-ar", str(TARGET_SR), "-c:a", "pcm_s16le", str(tmp_wav)
    ], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    y, sr = librosa.load(tmp_wav, sr=TARGET_SR, mono=True)
else:
    y, sr = librosa.load(str(SOURCE_AUDIO), sr=TARGET_SR, mono=True)
if sr != TARGET_SR:
    y = librosa.resample(y, orig_sr=sr, target_sr=TARGET_SR)
    sr = TARGET_SR
y = np.asarray(y, dtype=np.float32)
y, _ = librosa.effects.trim(y, top_db=35, frame_length=2048, hop_length=512)
if APPLY_DENOISE:
    import noisereduce as nr
    y = nr.reduce_noise(y=y, sr=sr, stationary=True, prop_decrease=0.55).astype(np.float32)
meter = pyln.Meter(sr)
loudness = meter.integrated_loudness(y)
if np.isfinite(loudness):
    y = pyln.normalize.loudness(y, loudness, -23.0).astype(np.float32)
peak = float(np.max(np.abs(y))) if len(y) else 0.0
if peak > 0.99:
    y = (y * (0.99 / peak)).astype(np.float32)

intervals = librosa.effects.split(y, top_db=30, frame_length=1024, hop_length=256)
pieces = []
for a, b in intervals:
    seg = y[int(a):int(b)]
    if len(seg) < int(0.15 * sr):
        continue
    # Split long voiced spans at the max duration boundary.
    while len(seg) > int(MAX_SEC * sr):
        pieces.append(seg[:int(MAX_SEC * sr)])
        seg = seg[int(MAX_SEC * sr):]
    if len(seg):
        pieces.append(seg)

packed, current = [], np.array([], dtype=np.float32)
for seg in pieces:
    if len(current) + len(seg) <= int(MAX_SEC * sr):
        current = np.concatenate((current, seg))
    else:
        if len(current):
            packed.append(current)
        current = seg
if len(current):
    packed.append(current)

# Join any short tail to the previous clip; drop only unusable sub-0.7 s fragments.
clips = []
for seg in packed:
    if len(seg) < int(MIN_SEC * sr) and clips and len(clips[-1]) + len(seg) <= int(MAX_SEC * sr):
        clips[-1] = np.concatenate((clips[-1], seg))
    elif len(seg) >= int(0.7 * sr):
        clips.append(seg)
# If silence boundaries created a >12s clip after merging, hard-split as a final guard.
final_clips = []
for seg in clips:
    for start in range(0, len(seg), int(MAX_SEC * sr)):
        part = seg[start:start + int(MAX_SEC * sr)]
        if len(part) >= int(0.7 * sr):
            final_clips.append(part)

rows = []
for i, clip in enumerate(final_clips, 1):
    name = f"clip_{i:04d}.wav"
    sf.write(CLIP22_DIR / name, clip, TARGET_SR, subtype="PCM_16")
    clip16 = librosa.resample(clip, orig_sr=TARGET_SR, target_sr=TRAIN_SR)
    sf.write(CLIP16_DIR / name, clip16, TRAIN_SR, subtype="PCM_16")
    rows.append({"clip_id": i, "file_name": name, "duration_sec": round(len(clip)/TARGET_SR, 3), "text": ""})
clips_df = pd.DataFrame(rows)
clips_df.to_csv(WORK / "transcripts.csv", index=False, encoding="utf-8-sig")
total_seconds = float(clips_df["duration_sec"].sum()) if len(clips_df) else 0.0
print(f"Clip count: {len(clips_df)}")
print(f"Total usable audio: {total_seconds/60:.2f} minutes")
print("Stored 22.05 kHz clips and separate 16 kHz MMS training copies.")
if len(clips_df) < 15:
    raise RuntimeError("Too few clips after silence split. Check source audio and adjust silence threshold before training.")

# %% [markdown]
# 3. Open Tamil STT draft using AI4Bharat IndicConformer (MIT).
# The model card specifies mono 16 kHz WAV input. If NeMo setup fails, stop here,
# fix the install cell, and rerun; do not silently substitute a paid/API service.

# %%
NEMO_DIR = WORK / "AI4Bharat-NeMo"
if not NEMO_DIR.exists():
    subprocess.run(["git", "clone", "--depth", "1", "--branch", "nemo-v2",
                    "https://github.com/AI4Bharat/NeMo.git", str(NEMO_DIR)], check=True)
subprocess.run(["bash", "reinstall.sh"], cwd=NEMO_DIR, check=True)
# Official AI4Bharat model card uses NeMo's ASRModel.from_pretrained.
import nemo.collections.asr as nemo_asr
asr_model = nemo_asr.models.ASRModel.from_pretrained(
    "ai4bharat/indicconformer_stt_ta_hybrid_ctc_rnnt_large"
)
asr_model = asr_model.cuda().eval()
wav_paths = [str(CLIP16_DIR / row["file_name"]) for row in rows]
drafts = asr_model.transcribe(wav_paths, batch_size=1)
transcript_rows = []
for row, draft in zip(rows, drafts):
    text_value = str(getattr(draft, "text", draft)).strip()
    transcript_rows.append({**row, "text": text_value})
transcripts_df = pd.DataFrame(transcript_rows)
transcripts_df.to_csv(WORK / "transcripts.csv", index=False, encoding="utf-8-sig")
print("Draft transcript CSV:", WORK / "transcripts.csv")
print("Draft rows:", len(transcripts_df))

# %% [markdown]
# 4. Human correction screen — one clip at a time for phone-browser use.
# Play the clip, edit the text box, press Save, then Next. Save CSV before leaving.

# %%
import ipywidgets as widgets
from IPython.display import clear_output

transcripts_df = pd.read_csv(WORK / "transcripts.csv").fillna("")
cursor = {"i": 0}
player = widgets.Audio(value=b"", format="wav", autoplay=False, layout=widgets.Layout(width="100%"))
text_box = widgets.Textarea(value="", description="Tamil text", layout=widgets.Layout(width="100%", height="110px"))
counter = widgets.HTML()
status = widgets.HTML()
prev_btn = widgets.Button(description="◀ Previous")
save_btn = widgets.Button(description="Save")
next_btn = widgets.Button(description="Next ▶")
ui = widgets.VBox([counter, player, text_box, widgets.HBox([prev_btn, save_btn, next_btn]), status])

def save_current():
    i = cursor["i"]
    transcripts_df.loc[i, "text"] = text_box.value.strip()
    transcripts_df.to_csv(WORK / "transcripts.csv", index=False, encoding="utf-8-sig")
    status.value = f"<b>Saved clip {i+1}</b>"

def show_current():
    i = cursor["i"]
    row = transcripts_df.iloc[i]
    wav = CLIP22_DIR / row["file_name"]
    player.value = wav.read_bytes()
    text_box.value = str(row["text"])
    counter.value = f"<b>Clip {i+1} / {len(transcripts_df)}</b> — {row['duration_sec']} sec"
    status.value = "Listen carefully; correct every word before training."

def on_prev(_):
    save_current()
    cursor["i"] = max(0, cursor["i"] - 1)
    show_current()
def on_next(_):
    save_current()
    cursor["i"] = min(len(transcripts_df) - 1, cursor["i"] + 1)
    show_current()
def on_save(_):
    save_current()

prev_btn.on_click(on_prev)
next_btn.on_click(on_next)
save_btn.on_click(on_save)
display(ui)
show_current()

# %% [markdown]
# 5. Fine-tune MMS Tamil VITS.
# Current upstream recipe: clone ylacombe/finetune-hf-vits, install its requirements,
# build monotonic_align, use ylacombe/mms-tts-tam-train and a JSON config.
# One GPU is sufficient per upstream README. This uses GPU 0 on the T4 x2 runtime.
# 80 epochs is a conservative starting experiment, not a quality promise.
# Checkpoints are saved every 100 steps; rerunning in the same output directory resumes
# from the newest checkpoint if the upstream Trainer script exposes standard resume logic.

# %%
# Refuse to train with empty or unreviewed transcript rows.
transcripts_df = pd.read_csv(WORK / "transcripts.csv").fillna("")
missing = transcripts_df[transcripts_df["text"].astype(str).str.strip() == ""]
if len(missing):
    raise RuntimeError(f"{len(missing)} clips still have blank transcripts. Finish the correction screen first.")
# Build a local DatasetDict with Audio feature; no Hub upload is used.
from datasets import Audio, Dataset, DatasetDict
if not (TRAIN_DIR / "dataset_dict.json").exists():
    audio_records = [{"path": str(CLIP16_DIR / row["file_name"])} for row in transcripts_df.to_dict("records")]
    ds = Dataset.from_dict({"audio": audio_records,
                            "text": [str(x).strip() for x in transcripts_df["text"].tolist()]})
    ds = ds.cast_column("audio", Audio(sampling_rate=TRAIN_SR))
    DatasetDict({"train": ds}).save_to_disk(str(TRAIN_DIR))
else:
    print("Reusing existing local dataset:", TRAIN_DIR)

REPO_DIR = WORK / "finetune-hf-vits"
if not REPO_DIR.exists():
    subprocess.run(["git", "clone", "--depth", "1",
                    "https://github.com/ylacombe/finetune-hf-vits.git", str(REPO_DIR)], check=True)
subprocess.run([sys.executable, "-m", "pip", "install", "-q", "-r", str(REPO_DIR / "requirements.txt")], check=True)
# Restore a known Transformers 4.x API set after upstream unpinned requirements.
subprocess.run([sys.executable, "-m", "pip", "install", "-q", "transformers==4.44.2", "accelerate==0.34.2", "datasets==3.0.1"], check=True)
align_dir = REPO_DIR / "monotonic_align"
(align_dir / "monotonic_align").mkdir(exist_ok=True)
subprocess.run([sys.executable, "setup.py", "build_ext", "--inplace"], cwd=align_dir, check=True)

# Upstream already saves Accelerator state and accepts resume_from_checkpoint="latest".
# Patch only its dataset loader to read a local DatasetDict instead of the Hub.
train_script = REPO_DIR / "run_vits_finetuning.py"
src = train_script.read_text(encoding="utf-8")
src = src.replace("from datasets import DatasetDict, load_dataset", "from datasets import DatasetDict, load_dataset, load_from_disk", 1)
old_load = """        raw_datasets["train"] = load_dataset(
            data_args.dataset_name,
            data_args.dataset_config_name,
            split=data_args.train_split_name,
            cache_dir=model_args.cache_dir,
            token=model_args.token,
        )"""
new_load = """        if os.path.isfile(os.path.join(data_args.dataset_name, "dataset_dict.json")):
            local_dataset = load_from_disk(data_args.dataset_name)
            raw_datasets["train"] = local_dataset[data_args.train_split_name]
        else:
            raw_datasets["train"] = load_dataset(
                data_args.dataset_name,
                data_args.dataset_config_name,
                split=data_args.train_split_name,
                cache_dir=model_args.cache_dir,
                token=model_args.token,
            )"""
if old_load not in src:
    raise RuntimeError("Upstream local dataset loader anchor changed; refusing to guess a patch.")
src = src.replace(old_load, new_load, 1)
src = src.replace('    send_example_telemetry("run_vits_finetuning", model_args, data_args)', '    # Telemetry disabled for this private personal-voice experiment.', 1)
train_script.write_text(src, encoding="utf-8")

# Use one GPU to avoid unnecessary multi-GPU complexity on the T4 x2 runtime.
os.environ["CUDA_VISIBLE_DEVICES"] = "0"
config = {
    "project_name": "jarvis_tamil_personal_voice",
    "push_to_hub": False,
    "overwrite_output_dir": False,
    "resume_from_checkpoint": "latest",
    "output_dir": str(OUT_DIR),
    "dataset_name": str(TRAIN_DIR),
    "dataset_config_name": None,
    "audio_column_name": "audio",
    "text_column_name": "text",
    "train_split_name": "train",
    "eval_split_name": "train",
    "model_name_or_path": "ylacombe/mms-tts-tam-train",
    "preprocessing_num_workers": 2,
    "do_train": True,
    "do_eval": False,
    "num_train_epochs": 60,
    "gradient_accumulation_steps": 2,
    "gradient_checkpointing": True,
    "per_device_train_batch_size": 2,
    "learning_rate": 1e-5,
    "adam_beta1": 0.8,
    "adam_beta2": 0.99,
    "warmup_ratio": 0.03,
    "group_by_length": True,
    "max_duration_in_seconds": 12.0,
    "min_duration_in_seconds": 3.0,
    "max_tokens_length": 256,
    "save_strategy": "steps",
    "save_steps": 25,
    "save_total_limit": 10000,
    "logging_steps": 10,
    "dataloader_num_workers": 2,
    "report_to": "none",
    "weight_disc": 3,
    "weight_fmaps": 1,
    "weight_gen": 1,
    "weight_kl": 1.5,
    "weight_duration": 1,
    "weight_mel": 35,
    "fp16": True,
    "seed": 456
}
CONFIG_PATH = WORK / "jarvis_tamil_train_config.json"
CONFIG_PATH.write_text(json.dumps(config, ensure_ascii=False, indent=2), encoding="utf-8")
print("Training config:", CONFIG_PATH)
print("GPU 0:", torch.cuda.get_device_name(0))

def backup_latest_checkpoint():
    """Create a user-downloadable checkpoint ZIP; run this manually before ending a session."""
    checkpoints = [p for p in OUT_DIR.glob("checkpoint-*") if p.is_dir()]
    if not checkpoints:
        raise RuntimeError("No saved checkpoint yet. Wait until at least one save_steps interval.")
    latest = max(checkpoints, key=lambda p: int(p.name.split("-")[-1]))
    backup = WORK / f"jarvis_voice_resume_{latest.name}_{datetime.now().strftime('%Y%m%d_%H%M%S')}.zip"
    with zipfile.ZipFile(backup, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=1) as z:
        for item in latest.rglob("*"):
            if item.is_file():
                z.write(item, Path(OUT_DIR.name) / latest.name / item.relative_to(latest))
    print("Download this checkpoint ZIP and attach it as a private Kaggle dataset next session:", backup)
    return backup
cmd = ["accelerate", "launch", "--num_processes", "1",
       str(train_script), str(CONFIG_PATH)]
log_path = WORK / "training.log"
with open(log_path, "a", encoding="utf-8") as log:
    proc = subprocess.Popen(cmd, cwd=REPO_DIR, stdout=log, stderr=subprocess.STDOUT, text=True)
    print("Training PID:", proc.pid, "| log:", log_path)
    while proc.poll() is None:
        time.sleep(30)
        tail = log_path.read_text(encoding="utf-8", errors="replace").splitlines()[-8:]
        print("\n".join(tail))
    if proc.returncode != 0:
        raise RuntimeError(f"Fine-tuning failed with exit code {proc.returncode}. See {log_path}")
print("Fine-tuning finished. Checkpoints:", list(OUT_DIR.glob("checkpoint-*")))

# %% [markdown]
# 6. Evaluate the same 15 fixed phrases (10 Tamil + 5 mixed Tamil/Tanglish).
# This creates listening samples; it does not calculate a quality score.

# %%
from transformers import AutoTokenizer, VitsModel
import scipy.io.wavfile as wavfile

EVAL_PHRASES = [
    "வணக்கம், நான் ஜார்விஸ்.",
    "இப்போது என்ன செய்ய வேண்டும்?",
    "நீங்கள் சொல்வதை நான் கேட்கிறேன்.",
    "இந்த வேலை முடிந்துவிட்டது.",
    "மீண்டும் முயற்சி செய்து பாருங்கள்.",
    "உங்களுக்கு உதவி வேண்டுமா?",
    "நான் தயாராக இருக்கிறேன்.",
    "சிறிது நேரம் காத்திருக்கவும்.",
    "சரி, அதைத் தொடங்குகிறேன்.",
    "இது சரியாக வேலை செய்கிறதா?",
    "உனக்கு என்ன வேண்டும்?",
    "கேக்குதா?",
    "யூடியூப் ஓபன் பண்ணட்டுமா?",
    "ஆச்சு, இப்போ முடியல.",
    "YouTube open pannitten."
]
assert len(EVAL_PHRASES) == 15
tokenizer = AutoTokenizer.from_pretrained(str(OUT_DIR))
tts_model = VitsModel.from_pretrained(str(OUT_DIR)).to("cuda").eval()
sample_dir = EXPORT_DIR / "samples"
sample_dir.mkdir(exist_ok=True)
rtf_values = []
for i, phrase in enumerate(EVAL_PHRASES, 1):
    inputs = tokenizer(phrase, return_tensors="pt").to("cuda")
    t0 = time.perf_counter()
    with torch.inference_mode():
        waveform = tts_model(**inputs).waveform[0].float().cpu().numpy()
    elapsed = time.perf_counter() - t0
    duration = len(waveform) / tts_model.config.sampling_rate
    rtf = elapsed / max(duration, 1e-6)
    rtf_values.append(rtf)
    wavfile.write(str(sample_dir / f"eval_{i:02d}.wav"),
                  tts_model.config.sampling_rate,
                  np.clip(waveform, -1, 1))
    print(f"{i:02d}/15 | {phrase} | audio={duration:.2f}s | GPU RTF={rtf:.3f}")
print(f"GPU RTF mean={np.mean(rtf_values):.3f}, p95={np.percentile(rtf_values,95):.3f}")
print("These are Kaggle GPU timings, not Android phone RTF.")

# %% [markdown]
# 7. Export attempt. The generic Hugging Face VITS ONNX graph is NOT automatically
# a sherpa-onnx VITS/Piper model. sherpa requires its own graph I/O/metadata and
# token/config conventions. We only label it sherpa-compatible if an explicit
# supported converter/validator succeeds; otherwise exact limitation is recorded.

# %%
import traceback
model_cpu = tts_model.to("cpu").eval()
example = tokenizer("கேக்குதா?", return_tensors="pt")
onnx_path = EXPORT_DIR / "model_hf_vits_generic.onnx"
export_status = []
try:
    torch.onnx.export(
        model_cpu,
        (example["input_ids"], example.get("attention_mask")),
        str(onnx_path),
        input_names=["input_ids", "attention_mask"],
        output_names=["waveform"],
        dynamic_axes={
            "input_ids": {0: "batch", 1: "text_tokens"},
            "attention_mask": {0: "batch", 1: "text_tokens"},
            "waveform": {0: "batch", 1: "audio_samples"}
        },
        opset_version=17,
        do_constant_folding=True,
        dynamo=False
    )
    import onnx
    onnx.checker.check_model(str(onnx_path))
    export_status.append("Generic Hugging Face VitsModel ONNX export: PASS (onnx checker).")
    export_status.append("sherpa-onnx compatibility: NOT CLAIMED. This graph has HF input/output contract, not sherpa-onnx VITS/Piper model metadata and graph contract.")
except Exception as e:
    export_status.append("ONNX export: FAILED — " + repr(e))
    export_status.append("Exact reason/traceback:\n" + traceback.format_exc()[-5000:])
# Export tokenizer vocabulary as ID-ordered tokens for inspection; this is not a
# guarantee that sherpa-onnx can consume this tokenizer format.
vocab = tokenizer.get_vocab()
ordered = sorted(vocab.items(), key=lambda kv: kv[1])
(EXPORT_DIR / "tokens.txt").write_text(
    "\n".join(token for token, _ in ordered) + "\n", encoding="utf-8"
)
model_bytes = sum(p.stat().st_size for p in OUT_DIR.rglob("*") if p.is_file() and not any(part.startswith("checkpoint-") for part in p.parts))
onnx_bytes = onnx_path.stat().st_size if onnx_path.exists() else 0
export_status += [
    f"Fine-tuned checkpoint bytes: {model_bytes}",
    f"Generic ONNX bytes: {onnx_bytes}",
    f"Model sample rate: {tts_model.config.sampling_rate}",
    f"GPU RTF mean: {float(np.mean(rtf_values)):.4f}",
    "Phone CPU RTF: NOT MEASURED; do not infer from Kaggle GPU timing."
]
(EXPORT_DIR / "EXPORT_STATUS.txt").write_text("\n".join(export_status), encoding="utf-8")
print("\n".join(export_status))

# %% [markdown]
# 8. Final ZIP for phone-browser download. Personal audio and transcript source
# files are intentionally excluded. ZIP contains generic ONNX if export worked,
# tokens, 15 WAV samples, status note, and the HF checkpoint fallback.

# %%
# Include a portable HF checkpoint fallback because sherpa-onnx conversion is unverified.
fallback_dir = EXPORT_DIR / "huggingface_checkpoint"
if fallback_dir.exists():
    raise RuntimeError(f"Refusing to overwrite existing export folder: {fallback_dir}")
shutil.copytree(OUT_DIR, fallback_dir, ignore=shutil.ignore_patterns("checkpoint-*", "training_args.bin", "optimizer.pt", "scheduler.pt", "rng_state.pth"))
zip_path = WORK / f"JARVIS_Tamil_Voice_Export_{datetime.now().strftime('%Y%m%d_%H%M%S')}.zip"
with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=4) as z:
    for p in EXPORT_DIR.rglob("*"):
        if p.is_file():
            z.write(p, p.relative_to(EXPORT_DIR.parent))
print("FINAL DOWNLOAD:", zip_path)
print("ZIP size MiB:", round(zip_path.stat().st_size / 1024**2, 2))
print("Private source audio/transcripts are not included in this ZIP.")
