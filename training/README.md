# JARVIS Colab training

Open training/JARVIS_Cloud_Data_and_LoRA.ipynb in Google Colab. Store the named values in Colab Secrets first, choose a free GPU runtime if available, then tap Runtime → Run all once.

The notebook retrieves this private GitHub repository using a read-only GITHUB_TOKEN, runs the chunked data pipeline, uploads only cleaned outputs to a private Hugging Face dataset repo named jarvis-data, runs a Qwen3-0.6B LoRA experiment, and uploads the adapter to a private model repo named jarvis-brain-lora. The notebook never downloads model weights to the phone. All model downloads/training occur inside Colab's temporary VM.

Free Colab GPU access is variable and not guaranteed. The training dataset currently contains a small hand-authored pilot set; the pipeline does not invent task labels from raw public text. The resulting metrics are pilot metrics, not proof of broad Tamil quality. A future cloud adapter serving integration still requires matching a Cloudflare Workers AI LoRA-capable base model and validating the adapter format.
