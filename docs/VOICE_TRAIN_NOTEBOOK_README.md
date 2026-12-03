# JARVIS Tamil voice notebook — README

This notebook is an experiment, not a promise of voice quality.

A single recording of about ten minutes is a small training set. It cannot guarantee that every Tamil word, name, Tanglish phrase, or sentence will sound correct. Short phrases may sound more consistent; unfamiliar words and longer sentences may be weak or mispronounced. Kingston must listen to all 15 generated samples and decide whether the result is usable. No quality score or accuracy claim is made.

The notebook:
1. Finds the attached MP3 under /kaggle/input.
2. Prepares mono 22.05 kHz clips and separate 16 kHz copies for the MMS Tamil model.
3. Creates IndicConformer draft transcripts and a one-clip-at-a-time correction screen.
4. Fine-tunes the Tamil MMS/VITS training checkpoint with local corrected data.
5. Generates 15 listening samples and reports measured Kaggle GPU RTF only.
6. Attempts a generic Hugging Face ONNX export. It does not claim sherpa-onnx compatibility.
7. Creates a ZIP containing the model/export fallback, tokens and samples, excluding the source MP3 and transcript CSV.

## Reproducibility pins
The notebook starts with a conservative compatibility set:
- Transformers 4.44.2
- Accelerate 0.34.2
- Datasets 3.0.1
- Librosa 0.10.2.post1

The upstream ylacombe/finetune-hf-vits requirements currently declare minimums (transformers>=4.35.1, datasets[audio]>=2.14.7, accelerate>=0.24.1) rather than a fully locked environment. The notebook installs upstream requirements and then restores the above pins. Kaggle execution has not been performed here; dependency compatibility and actual GPU memory use remain unverified.

## Expected runtime and memory
Planning estimate only: roughly 2–5 hours for package/model setup, transcription, correction, training and export, depending on Kaggle downloads, clip count and runtime load. This is not a measured benchmark. Training uses one T4 GPU, not both. Batch size 2 with fp16 and gradient checkpointing is expected to be a reasonable starting point, but memory fit is unverified until Kingston runs it. If CUDA reports out-of-memory, set per_device_train_batch_size to 1 and gradient_accumulation_steps to 4, then restart from the latest checkpoint.

## License
The MMS Tamil base is CC-BY-NC 4.0. Fine-tuned derivatives inherit the non-commercial restriction. Personal/non-commercial use only; do not publish or commercially use the result.
