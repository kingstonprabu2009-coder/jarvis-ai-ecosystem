#!/usr/bin/env python3
"""Prepare the CC-BY-4.0 Piper Rasa ONNX model for sherpa-onnx."""
import json
import sys
from pathlib import Path
import onnx

model_path = Path(sys.argv[1])
config_path = Path(sys.argv[2])
tokens_path = Path(sys.argv[3])
config = json.loads(config_path.read_text(encoding="utf-8"))
if config.get("phoneme_type") not in (None, "espeak"):
    raise SystemExit("Unsupported Piper phoneme_type; expected eSpeak")
if config.get("espeak", {}).get("voice") != "ta":
    raise SystemExit("Unexpected Rasa voice language; refusing to build wrong language")
if int(config.get("audio", {}).get("sample_rate", 0)) != 22050:
    raise SystemExit("Unexpected sample rate; expected 22050 Hz")

id_map = config.get("phoneme_id_map")
if not isinstance(id_map, dict) or not id_map:
    raise SystemExit("Piper phoneme_id_map missing")
with tokens_path.open("w", encoding="utf-8", newline="\n") as out:
    for symbol, ids in id_map.items():
        if symbol == "\n" or not ids:
            continue
        out.write(f"{symbol} {int(ids[0])}\n")

model = onnx.load(str(model_path))
while len(model.metadata_props):
    del model.metadata_props[-1]
metadata = {
    "model_type": "vits",
    "comment": "piper",
    "language": config.get("language", {}).get("name_english", "Tamil"),
    "voice": config["espeak"]["voice"],
    "has_espeak": "1",
    "n_speakers": str(config.get("num_speakers", 1)),
    "sample_rate": str(config["audio"]["sample_rate"]),
}
for key, value in metadata.items():
    entry = model.metadata_props.add()
    entry.key = key
    entry.value = value
onnx.save(model, str(model_path))
print(f"Prepared Piper Rasa Male: {model_path.stat().st_size} bytes; {len(id_map)} phoneme entries")
