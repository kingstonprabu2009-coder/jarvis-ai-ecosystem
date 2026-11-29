# Step 0 — Stack research (2026-11-29)
| Area | Decision | Free-use reality / limitation |
|---|---|---|
| LLM | Local-first small quantized Qwen family; model router never silently substitutes | Device RAM/thermal limits decide model size. Hosted frontier models require substantial compute. |
| Hosted inference | Optional Cloudflare Workers AI | Documented free allocation 10,000 Neurons/day; needs account/token, so not keyless. Workers Free documents 100,000 requests/day and 10 ms CPU/request. |
| Hugging Face | Not baseline | Current pricing says Free users have no included Inference Provider credits; do not depend on it as free hosting. |
| Tamil STT | Shruti Tamil | Apache-2.0, 29.7 MB, offline Tamil+English; vendor reports 10.8x realtime on Galaxy F62. Must benchmark on target phone. |
| Tamil TTS | Kuyil | Small Tamil/Tanglish model; CC BY 4.0 weights with attribution. Runtime/voice quality needs device test. |
| Video | Media3 Transformer + Composition + custom OpenGL ES effects | MediaCodec hardware encode/decode; multi-asset composition, overlays/PiP and audio mix. Official docs list crossfades unsupported in Composition; custom timeline/effects needed. |
| Hologram | OpenGL ES 3.x for 3D orb/instanced particles; Compose HUD; AGSL optional | AGSL RuntimeShader is API 33+ Canvas/RenderNode fragment shading, not a 3D particle engine. |
## Sources
- https://huggingface.co/docs/inference-providers/pricing
- https://developers.cloudflare.com/workers/platform/limits/
- https://developers.cloudflare.com/workers-ai/platform/limits/
- https://developers.cloudflare.com/workers-ai/platform/pricing/
- https://github.com/udgamlabs/shruti and https://huggingface.co/udgamlabs/shruti-tamil
- https://github.com/zhagaramlabs/kuyil
- https://developer.android.com/media/media3/transformer
- https://developer.android.com/media/media3/transformer/composition
- https://developer.android.com/develop/ui/views/graphics/agsl
Cloudflare requires credentials; Hugging Face free hosted inference is not dependable. Default route remains disabled until a local model is explicitly configured. No datasets imported.
