# JARVIS Tamil and Tanglish corpus sources

Collected through the manual GitHub Actions `tamil-rag-ingest` job. The collector streams public datasets, removes obvious email/URL/social-handle/phone patterns, de-duplicates sentences, and ingests licensed text for retrieval only. No model-generated training data is created.

| Dataset | Intended language | License recorded by collector | Rows scanned | Accepted unique sentences |
|---|---|---:|---:|---:|
| [mozhi-ai/tamil-corpus](https://huggingface.co/datasets/mozhi-ai/tamil-corpus) | Tamil script | CC-BY-SA-4.0 | 5,433 | 5,000 |
| [vishnu-n/Tanglish-Corpus-185k](https://huggingface.co/datasets/vishnu-n/Tanglish-Corpus-185k) | Romanized Tamil / Tanglish | CC-BY-4.0 claimed by uploader; third-party comment provenance requires review | 12,561 | 12,000 |

Counts above are from successful historical collection/ingestion workflow run `46251343509`. The Tanglish source is now excluded from future ingestion pending independent provenance/rights review; the published card describes YouTube/Reddit comment sources, so its uploader-declared CC-BY tag is not treated as sufficient evidence for downstream redistribution. That run produced 1,058 RAG chunks and 20 raw-example documents; `model_generated_data=0`. Counts are capped accepted rows, not the full dataset sizes. Review the upstream dataset cards and their license terms before redistribution.

## Runtime usage controls

Cloud AI requests are protected by an atomic per-user UTC-day cap. The default is 20 inference attempts per user per UTC day; the Worker can override it with `JARVIS_DAILY_AI_REQUEST_LIMIT` (bounded to 1–100). A request consumes one slot before inference, including failed attempts, to prevent retries from bypassing the cap.

## Voice roadmap

Kuyil male/female TTS and Shruti Tamil STT are not integrated or verified in the Android runtime. The app must report them as unavailable until their actual model/runtime packages, licenses, device compatibility, and microphone/speaker tests are completed. Android's installed TTS engine is only an optional user-selected fallback; JARVIS does not claim it is Kuyil.

## Video-editing reference catalog (reference metadata only; not yet ingested as a full style library)

| Source | Link | License / terms | Rows collected | Status |
|---|---|---|---:|---|
| AndroidX Media3 Transformer samples | https://github.com/androidx/media | Apache-2.0 | 0 | Reference identified; recipes not yet extracted |
| FFmpeg filters documentation | https://ffmpeg.org/ffmpeg-filters.html | FFmpeg documentation / project license | 0 | Reference identified; recipes not yet extracted |
| gl-transitions | https://github.com/gl-transitions/gl-transitions | MIT (repository) | 0 | Reference identified; transition metadata not yet ingested |
| Lottie Android | https://github.com/airbnb/lottie-android | Apache-2.0 | 0 | Reference identified; animation metadata not yet ingested |
| MoviePy | https://github.com/Zulko/moviepy | MIT | 0 | Reference identified; no extraction yet |
| Remotion | https://github.com/remotion-dev/remotion | License varies by package/use; review terms | 0 | Reference identified; no extraction yet |
| Shotcut | https://github.com/mltframework/shotcut | GPL-3.0 | 0 | Reference identified; no extraction yet |
| Kdenlive | https://invent.kde.org/multimedia/kdenlive | GPL-2.0-or-later | 0 | Reference identified; no extraction yet |
| OpenShot | https://github.com/OpenShot/openshot-qt | GPL-3.0 | 0 | Reference identified; no extraction yet |
| Olive | https://github.com/olive-editor/olive | GPL-3.0 | 0 | Reference identified; no extraction yet |

No tutorial transcripts, stock footage, LUTs, Shadertoy shaders, caption-style collections, or user reference media have been ingested. Counts are zero until a verified collector reports otherwise. Do not infer permission to redistribute media from a search result; record each asset's individual license before use.

## App and runtime verification status

The app now has an immediate user-message + `Thinking…` placeholder before its asynchronous cloud request; it replaces that placeholder with the real cloud answer or the actual error text and persists the final pair. LIVE is the default landing screen and now hosts the particle orb. The bottom navigation is limited to LIVE, CHAT, VOICE. Instrumentation tests are added for Settings metadata and an isolated invalid-token chat error. A real authenticated AI answer cannot be proven by CI without a dedicated non-owner test account and credential; the workflow deliberately does not use the real owner email or bootstrap invite.

## New Tanglish collection policy

The daily collector now targets `community-datasets/offenseval_dravidian` / `tamil` (CC BY 4.0; human-annotated research corpus) and filters to Romanized rows plus obvious PII. Exact accepted Tanglish row count will be recorded by the first scheduled run; it is not guessed in advance. The previous 12,000-row Tanglish ingest remains a historical cloud corpus slice and is not expanded automatically.
