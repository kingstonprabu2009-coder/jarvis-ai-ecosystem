# JARVIS LoRA experiment (Colab)

1. Open a new Google Colab notebook and select a free GPU runtime if one is available.
2. Clone the private JARVIS repository in that notebook (or upload this `training/` folder).
3. Install dependencies: `pip install -U transformers datasets peft bitsandbytes accelerate`
4. Run `python training/finetune_lora_colab.py` from the repository root.

The script uses the Apache-2.0 Qwen3-0.6B base model and the small, hand-authored JSONL examples in `mini_dataset.jsonl`. It reports before/after exact-match and valid-JSON rates on a held-out split, then saves a local adapter. It does not train on commercial assistant outputs, upload data, or require API keys. The tiny dataset is only a pipeline smoke experiment; it is not sufficient evidence of general Tamil quality or production performance. Colab GPU access is variable and not guaranteed.
