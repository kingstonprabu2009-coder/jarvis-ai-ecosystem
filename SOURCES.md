# JARVIS Tamil and Tanglish corpus sources

Collected through the manual GitHub Actions `tamil-rag-ingest` job. The collector streams public datasets, removes obvious email/URL/social-handle/phone patterns, de-duplicates sentences, and ingests licensed text for retrieval only. No model-generated training data is created.

| Dataset | Intended language | License recorded by collector | Rows scanned | Accepted unique sentences |
|---|---|---:|---:|---:|
| [mozhi-ai/tamil-corpus](https://huggingface.co/datasets/mozhi-ai/tamil-corpus) | Tamil script | CC-BY-SA-4.0 | 5,433 | 5,000 |
| [vishnu-n/Tanglish-Corpus-185k](https://huggingface.co/datasets/vishnu-n/Tanglish-Corpus-185k) | Romanized Tamil / Tanglish | CC-BY-4.0 | 12,561 | 12,000 |

Counts above are from successful collection/ingestion workflow run `46251343509`. That run produced 1,058 RAG chunks and 20 raw-example documents; `model_generated_data=0`. Counts are capped accepted rows, not the full dataset sizes. Review the upstream dataset cards and their license terms before redistribution.

## Runtime usage controls

Cloud AI requests are protected by an atomic per-user UTC-day cap. The default is 20 inference attempts per user per UTC day; the Worker can override it with `JARVIS_DAILY_AI_REQUEST_LIMIT` (bounded to 1–100). A request consumes one slot before inference, including failed attempts, to prevent retries from bypassing the cap.

## Voice roadmap

Kuyil male/female TTS and Shruti Tamil STT are not integrated or verified in the Android runtime. The app must report them as unavailable until their actual model/runtime packages, licenses, device compatibility, and microphone/speaker tests are completed. Android's installed TTS engine is only an optional user-selected fallback; JARVIS does not claim it is Kuyil.
