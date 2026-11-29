# JARVIS data sources and licenses
| Component | Use | Source | License |
|---|---|---|---|
| Kotlin / Android SDK | Native app | https://developer.android.com/ | Android SDK terms |
| Jetpack Compose / AndroidX | UI and lifecycle | https://github.com/androidx/androidx | Apache-2.0 |
| Media3 Transformer | Video export | https://github.com/androidx/media | Apache-2.0 |
| FastAPI | Backend API | https://github.com/fastapi/fastapi | MIT |
| Pydantic | API validation | https://github.com/pydantic/pydantic | MIT |
| Uvicorn | ASGI server | https://github.com/encode/uvicorn | BSD-3-Clause |
| pytest | Backend tests | https://github.com/pytest-dev/pytest | MIT |
| JUnit | Android unit tests | https://github.com/junit-team/junit4 | EPL-1.0 |
| Shruti Tamil | Planned offline STT | https://github.com/udgamlabs/shruti | Apache-2.0 code/engine and model weights; not bundled |
| Kuyil | Planned Tamil TTS | https://github.com/zhagaramlabs/kuyil | Apache-2.0 code; CC BY 4.0 model weights with upstream NOTICE/attribution; not bundled |
| Owner logo upload | Credit display | Current conversation upload | User-provided; stored as assets/kingston_logo.png |
| Qwen3-0.6B | Candidate on-device language model | https://huggingface.co/Qwen/Qwen3-0.6B | Apache-2.0; not bundled |
| llama.cpp | Planned Android inference runtime | https://github.com/ggml-org/llama.cpp | MIT; not bundled |
| Shruti Cactus engine | Planned native Tamil STT runtime | https://github.com/udgamlabs/shruti | Apache-2.0; not bundled |
| Android Graphics Shading Language | Optional UI shaders | https://developer.android.com/develop/ui/views/graphics/agsl | Android platform API; no third-party asset |
No external training datasets imported. Add every future model, font, dataset, sound and shader source before use.


## Research and stack decision
See [STEP0_RESEARCH.md](STEP0_RESEARCH.md) for model, hosting, Tamil speech, Media3, GLES/AGSL choices and current free-tier caveats.
| JARVIS LoRA mini dataset | Synthetic training/evaluation examples authored specifically for this project | training/mini_dataset.jsonl | Original JARVIS content; no external dataset |
| Qwen3-0.6B LoRA base | Optional Colab adapter experiment | https://huggingface.co/Qwen/Qwen3-0.6B | Apache-2.0 |
| Hugging Face Transformers / PEFT / Datasets / bitsandbytes | Optional LoRA experiment dependencies | https://github.com/huggingface/transformers ; https://github.com/huggingface/peft ; https://github.com/huggingface/datasets ; https://github.com/bitsandbytes-foundation/bitsandbytes | Apache-2.0; verify exact dependency versions before distributing |
