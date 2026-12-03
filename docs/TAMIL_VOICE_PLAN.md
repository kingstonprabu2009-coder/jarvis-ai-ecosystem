# JARVIS Tamil personal-voice experiment

## Scope
- Private, personal-use experiment using Kingston's own recorded Tamil voice.
- Source audio remains in the private Kaggle dataset Jarvis-voice.
- Audio, corrected transcripts, checkpoints and generated model files stay in Kaggle /kaggle/working; do not commit or upload them to this repository or CI.
- No cloud Worker, D1, secrets, paid service, Gemini, Google AI API or third-party hosted inference is used.

## Base model and license
- Fine-tuning checkpoint: ylacombe/mms-tts-tam-train.
- It is a training-ready Tamil MMS/VITS checkpoint derived from Meta's facebook/mms-tts-tam.
- The MMS Tamil model is licensed CC-BY-NC 4.0 (Creative Commons Attribution-NonCommercial 4.0).
- The ylacombe/finetune-hf-vits project explicitly states that fine-tuned MMS derivatives inherit the base model's license.
- Therefore this experiment is non-commercial and personal-use only. Do not sell it, monetize it, use it commercially, or publish/share the fine-tuned model unless the license obligations and permissions are reviewed first. If distributing a permitted copy, provide required attribution and the license notice.

References:
- https://huggingface.co/facebook/mms-tts-tam
- https://huggingface.co/ylacombe/mms-tts-tam-train
- https://github.com/ylacombe/finetune-hf-vits

## Training design
- Source is discovered by walking /kaggle/input; no fixed dataset path is assumed.
- Original is converted to mono 22.05 kHz, silence-trimmed, optionally lightly denoised, loudness-normalized, and split into 3–12 second clips.
- Separate 16 kHz copies are made because the MMS Tamil VITS config specifies a 16 kHz sample rate.
- IndicConformer Tamil drafts the transcript locally in Kaggle; Kingston must listen and correct each clip before training.
- Training uses one of the two T4 GPUs, mixed precision, batch size 2, gradient accumulation 2, 60 epochs, and checkpoints every 25 steps. These are cautious starting settings, not validated optimums.
- resume_from_checkpoint="latest" is enabled. For a new Kaggle session, export the latest checkpoint with backup_latest_checkpoint(), download it, attach it as a private Kaggle dataset, then rerun the notebook.

## Export limitation
The notebook attempts a generic Hugging Face VitsModel ONNX export and validates it with ONNX checker. This does not make it a sherpa-onnx VITS/Piper model. sherpa-onnx expects its own model graph I/O and metadata/token/config conventions; the generic Transformers ONNX graph does not automatically satisfy that contract. The notebook records the exact export result and does not claim sherpa compatibility. The Hugging Face checkpoint is included as a fallback.

## Privacy
Never attach the source audio, transcript CSV, or personal voice checkpoint to a public dataset, repository, or CI artifact. Keep all Kaggle datasets private. The final export ZIP intentionally excludes the source MP3 and transcript CSV.
