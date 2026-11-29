## Step 0 — technology research (checked 29 Nov 2026)

### Model and hosting decision
- Practical offline baseline: Qwen3-0.6B (Apache-2.0, 0.6B parameters, 32K context, 100+ languages) converted to GGUF and quantized for llama.cpp. This is a low-resource fallback, not a frontier model; verify Tamil quality on a local benchmark before calling it the primary brain. Keep the router explicit and show "model unavailable" rather than silently substituting.
- Higher-quality reasoning/coding: use a user-selected, locally hosted larger Qwen3 family model or DeepSeek-R1 distilled weights only when device RAM and storage permit. Large frontier open-weight models are not practical on a mid-range phone.
- llama.cpp is the preferred Android inference runtime: upstream documents Android NDK arm64-v8a builds. Use a portable NDK build, GGUF model files downloaded on demand with license acceptance where required, and expose model name/quantization in settings.
- Cloudflare Workers AI Free currently allocates 10,000 Neurons/day, resets at 00:00 UTC; overage needs a paid plan. Several current frontier models require paid billing. Therefore it is an optional, quota-limited user-configured route, not a guaranteed free always-on brain.
- Hugging Face Inference Providers free credits are not dependable for a no-payment product: docs currently show Free users receive no included credits (some older docs show $0.10, so check live billing before enabling). Do not rely on it.
- Google Colab free GPU is best for occasional experiments/LoRA, not production hosting: GPU availability and usage limits are dynamic and unpublished; free notebooks run at most 12 hours, depending on availability and usage.
- For narrow LoRA, provide a Colab notebook using openly licensed, documented Tamil/edit-plan data; never train on copied commercial-assistant outputs. Record dataset license and test set. Colab availability means training is best-effort, not a guaranteed service.

### Tamil speech
- Shruti Tamil: 29.7 MB, offline Tamil+English STT. The model and engine are Apache-2.0; the official project documents Android integration through Cactus native C API or sherpa-onnx packs. The ONNX Tamil build has a documented quality caveat; validate on-device before selecting it. Shruti's own reported results note that noise/music were not tested and the native model is not a magic perfect recognizer.
- Kuyil: small Tamil and Tanglish TTS, Apache-2.0 code; released weights are CC BY 4.0 with separate NOTICE and upstream IndicTTS attribution/resale ambiguity. Bundle the exact model NOTICE and attribution. It is a good candidate but should remain opt-in until inference and voice tests run.
- No Google TTS fallback. Expose unavailable model/voice clearly.

### Video editing
- Media3 Transformer is the native Android export foundation: hardware MediaCodec decode/encode plus OpenGL effects; official docs support trim, scale, rotate, overlays, filters, HDR/slow-motion processing, and export.
- For true multi-track timelines, use Composition + EditedMediaItemSequence: separate sequences can represent sequential clips, overlay tracks/PiP, and background audio. Apply clip-level Effects for per-clip looks and composition-level Effects for global grading.
- OpenGL ES 2.0/3.x custom GLSL is the effect/transition engine for bespoke GPU work. Media3 handles codec orchestration and standard transforms; custom GLSL passes should implement unsupported effects. Lottie is appropriate for vector motion overlays, not video compositing/rendering itself.
- AGSL RuntimeShader is useful for UI/HUD effects on Android 13+ but not a replacement for a full video timeline engine. Maintain GLES fallback for API 26+.
- No FFmpeg binary is bundled by default: GPL/LGPL and codec patent/distribution considerations need a per-component license audit. Prefer Media3 and original GLSL first.

### Holographic UI
- Use a dedicated GLSurfaceView/OpenGL ES renderer for the orb, rings and GPU particles. Keep Compose for HUD, controls, text and accessibility. Avoid drawing thousands of particles with Compose Canvas per frame.
- Use instanced rendering/point sprites, additive blending, fixed-size buffers, adaptive particle count, frame-time sampling, and battery saver. AGSL is a separate optional Android 13+ layer for 2D HUD glows.
- The current prototype has a GLES2 particle field and one rotating ring; it is a visual prototype, not yet the specified fully volumetric multi-ring sphere. Performance claims require device profiling.

### Selected stack
| Area | Choice | Why / limits |
|---|---|---|
| Brain API | FastAPI + SQLite initially | Small self-hostable foundation; needs auth hardening and deployment |
| Local LLM | llama.cpp + quantized Qwen3-0.6B first | Apache-2.0, realistic low-RAM starting point; modest quality |
| Hosted inference | Optional Workers AI | Free 10K Neurons/day only; no guaranteed frontier access |
| STT/TTS | Shruti Tamil + Kuyil | Offline candidates; model files/NOTICE and Android integration still required |
| Video | Media3 Transformer Composition + GLES shaders | Best Android-native foundation; advanced effects need custom code |
| UI | Compose HUD + GLES orb | GPU rendering for particles; AGSL optional on API 33+ |
| LoRA | Colab notebook | Free GPU is intermittent; benchmark before/after and publish data provenance |

Research sources:
- Qwen3-0.6B model card/license: https://huggingface.co/Qwen/Qwen3-0.6B
- llama.cpp Android NDK guide: https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md
- Cloudflare Workers AI pricing and limits: https://developers.cloudflare.com/workers-ai/platform/pricing/
- Hugging Face Inference Providers billing: https://huggingface.co/docs/inference-providers/pricing
- Google Colab resource limits: https://research.google.com/colaboratory/faq.html
- Shruti Tamil: https://udgamlabs.com/models/shruti/tamil and https://github.com/udgamlabs/shruti
- Kuyil model/code/license notes: https://github.com/zhagaramlabs/kuyil
- Media3 Transformer: https://developer.android.com/media/implement/editing-app
- Media3 Composition: https://developer.android.com/media/media3/transformer/composition
- Android AGSL: https://developer.android.com/develop/ui/views/graphics/agsl
