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

## Cloud-first revision — 29 Nov 2026
- Selected hosted brain: Cloudflare Workers + Workers AI + D1 + R2. Primary free-tier chat candidate: @cf/zai-org/glm-4.7-flash (multilingual, 131,072-token context, reasoning and function calling; listed in the current Workers AI model catalog and not marked deprecated). Do not assume unlimited inference: Workers AI free allocation is 10,000 Neurons/day, resets at 00:00 UTC; requests fail when quota is exhausted. The 27B Qwen3.8 model is not the default; the older Qwen3-30B-A3B model is marked deprecated in the current catalog.
- Workers Free plan: 100,000 requests/day, 10 ms CPU time per invocation, 128 MB memory and 50 subrequests per invocation. This is suitable for a thin authenticated API and routing, not for running a custom large model inside the Worker.
- D1 Free: 5 million rows read/day, 100,000 rows written/day and 5 GB total account storage; current D1 limits list a 500 MB maximum size per free database. Daily limits reset at 00:00 UTC and operations fail when exceeded.
- R2 Standard free tier: 10 GB-month storage, 1 million Class A operations/month, 10 million Class B operations/month, and no egress charges. R2 storage and operation quotas are separate from Workers AI quota.
- Hugging Face Inference Providers is not selected as the production fallback: current official pricing docs say Free accounts receive no included credits. Older pages showed $0.10; rely on the current pricing page, not the stale figure.
- Colab free tier: GPU availability is dynamic and not guaranteed; Google says free notebooks run for at most 12 hours depending on availability and usage. Training must be best-effort and report skipped/no-GPU honestly.
- Optional phone model candidate: ggml-org/Qwen3.5-0.8B-GGUF, Apache-2.0. Q4_0 file is 563 MB. llama.cpp documents Android builds and Android inference. This is a small fallback, not comparable to the cloud model. The model is not bundled; it is offered as a user-triggered download. The current APK has not integrated the inference runtime, so its enable switch remains disabled.
- Cloudflare AI routing and cloud quota errors are surfaced explicitly. No fake offline reply and no silent switch to local.
