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

The app now has an immediate user-message + `Thinking…` placeholder before its asynchronous cloud request; it replaces that placeholder with the real cloud answer or the actual error text and persists the final pair. LIVE is the default landing screen and now hosts the particle orb. The bottom navigation is limited to LIVE, CHAT, VOICE and WORKSPACE. Instrumentation tests are added for Settings metadata and an isolated invalid-token chat error. A real authenticated AI answer cannot be proven by CI without a dedicated non-owner test account and credential; the workflow deliberately does not use the real owner email or bootstrap invite.

## New Tanglish collection policy

The daily collector now targets `community-datasets/offenseval_dravidian` / `tamil` (CC BY 4.0; human-annotated research corpus) and filters to Romanized rows plus obvious PII. Exact accepted Tanglish row count will be recorded by the first scheduled run; it is not guessed in advance. The previous 12,000-row Tanglish ingest remains a historical cloud corpus slice and is not expanded automatically.

## 2026-11-29 — Mobile voice, editing and motion-graphics research

| Source | License / commercial-use assessment | Intended use / decision |
|---|---|---|
| https://github.com/k2-fsa/sherpa-onnx | Apache-2.0 for sherpa-onnx code; model weights retain their own separate licenses | Candidate on-device TTS runtime for Android; use official Android integration and verify every model license separately. |
| https://k2-fsa.github.io/sherpa/onnx/android/build-sherpa-onnx.html | Documentation for official Android build; runtime license Apache-2.0 | Android native integration reference; no untrusted build scripts executed during research. |
| https://huggingface.co/tinisoft/piper-ta_IN-rasa_male-medium | CC-BY-4.0, commercial use allowed with attribution | Primary male Tamil Piper ONNX candidate; 22.05 kHz, medium quality, eSpeak Tamil phoneme backend. Benchmark before selecting as default. |
| https://huggingface.co/tinisoft/piper-ta_IN-rasa_female-medium | CC-BY-4.0 | Female Tamil comparison candidate only; not the requested male default. |
| https://huggingface.co/facebook/mms-tts-tam | CC-BY-NC-4.0, non-commercial only | Excluded from JARVIS commercial-use path. |
| https://huggingface.co/indicnode/mms-tts-tam | CC-BY-NC-4.0, non-commercial only | Excluded from JARVIS commercial-use path. |
| https://developer.android.com/media/implement/editing-app | AndroidX Media3 libraries under their published AndroidX terms; verify component notices in distribution | Official reference for trimming, scaling, rotation, overlays, filters and export in the existing Android editor. |
| https://github.com/Inexra/opencut-mobile | MIT for starter project; Media3 dependencies have their own terms | Reference only for a minimal native Android timeline, trimming, 9:16 export and captions; do not copy code without a separate compatibility review. |
| https://github.com/zaitxcode/opencut | MIT (as declared by upstream) | Feature research for multi-track editing, text/effect layers, keyframes, color grading and transitions; not imported. |
| https://github.com/artcraft-android/capcraft-android | Upstream repository provides LICENSE and THIRD_PARTY_NOTICES; verify exact revision/license before reuse | Feature research for effects, transitions, animated text and timeline design; no code imported. |
| https://github.com/airbnb/lottie-android | Apache-2.0 | Candidate lightweight vector motion graphics and animated badges. |
| https://github.com/itsluminous/ClearMovie | Apache-2.0 | Reference for offline editing architecture and packaged font/license notices; no code imported. |
| https://huggingface.co/datasets/ai4bharat/Rasa | Dataset terms must be reviewed at dataset revision before any further use | Provenance for the Rasa expressive Tamil speech voice; model card cites this dataset. Do not ingest raw dataset into JARVIS without license and consent review. |
| https://huggingface.co/sulabhkatiyar/indic-tiny-tts-tamil | Acoustic model CC-BY-4.0; vocoder MIT; code MIT per model card | Alternate Tamil TTS candidate for later benchmark; male-speaker suitability and sherpa-onnx compatibility must be established before use. |

**Research constraints:** No commercial-AI generated outputs, scraped endpoints, private/gated data, or untrusted code were used. The MMS checkpoints are explicitly excluded because their CC-BY-NC-4.0 license does not permit the intended commercial use. No model has been downloaded or bundled in this research-only pass.

## 2026-11-29 — Integrated offline Tamil male voice

| Component | Pinned source | License / obligations | Integration |
|---|---|---|---|
| Piper Tamil Rasa Male medium | [tinisoft/piper-ta_IN-rasa_male-medium](https://huggingface.co/tinisoft/piper-ta_IN-rasa_male-medium/tree/0b041f8e882b1e6f41f427169be25bcb0e94f352) at revision `0b041f8e882b1e6f41f427169be25bcb0e94f352` | CC-BY-4.0; attribution required; commercial use allowed | Bundled as a CI-generated Android asset, converted to sherpa-onnx VITS metadata and `tokens.txt`; 22,050 Hz male Tamil voice. Model weights are not committed to Git. |
| sherpa-onnx Android runtime | [k2-fsa/sherpa-onnx v2.0.3](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.3) | Apache-2.0 | Official Android AAR; pinned SHA-256 `4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50`; CPU inference. |
| Piper phonemizer | [csukuangfj/piper-phonemize v1.6.1](https://github.com/csukuangfj/piper-phonemize/tree/v1.6.1) | GPL-3.0-or-later; commercial use is permitted, but distribution of the linked app/runtime must satisfy GPL source and notice obligations | Android JitPack dependency; converts the Tamil-script speech-normalization output into phoneme codepoints for the single sherpa-onnx Piper Rasa voice. Corresponding source and license are publicly available at the pinned upstream revision. |
| Voice provenance | [AI4Bharat Rasa dataset](https://huggingface.co/datasets/ai4bharat/Rasa), [INTERSPEECH 2024 paper](https://arxiv.org/abs/2407.14056) | Dataset/model card attribution terms apply; raw dataset is not bundled | Credit: tinisoft, “Piper Tamil — Rasa Male (medium),” trained on the male speaker of AI4Bharat Rasa. Citation: Praveen Srinivasa Varadhan, Ashwin Sankar, Giri Raju, and Mitesh M. Khapra, “Rasa: Building Expressive Speech Synthesis Systems for Indian Languages in Low-resource Settings,” Proc. INTERSPEECH 2024. |

The Android VOICE screen identifies the model and its license. No Android system TTS, Google TTS, or other voice fallback is selected. The CI emulator test synthesizes a WAV using the same bundled model and sherpa-onnx runtime; a sample WAV and synthesis metrics are uploaded as CI proof. Device playback latency and POCO M3 performance still require device measurement.


## Cloudflare Workers AI Neuron accounting rates (2026-11-29)

- [Cloudflare Workers AI pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/): Whisper large-v3-turbo is billed by audio minute; the Worker parses the WAV `data` chunk and uses 46.63 Neurons per audio minute.
- GLM-4.7-Flash: 5,500 input / 36,400 output Neurons per million tokens.
- Gemma 4 26B: 9,091 input / 27,273 output Neurons per million tokens.
- Gemma SEA-LION v4 27B: 31,876 input / 50,488 output Neurons per million tokens.
- D1 stores per-user and account-wide UTC-day totals in one shared pool, with atomic reservations before inference and settlement from provider token usage where available. When a provider omits token counts, the response marks the fallback as estimated and increments `estimated_token_requests`. Both caps reset at 00:00 UTC.

| Tiny Malaysian STT Transducer — streaming/320ms | https://huggingface.co/Scicom-intl/Tiny-Malaysian-STT-Transducer/tree/932ac5e/streaming/320ms | Apache-2.0 | Int8 Zipformer transducer; 16 kHz, 80-dim features; Tamil/English/Malay/Mandarin; streaming 320 ms chunks. Tamil accuracy is benchmarked on public datasets and still requires a Tamil Nadu accent test. Packaged files are pinned to revision `932ac5e`; SHA256 values are recorded in `LICENSES/TINY-MALAYSIAN-STT-ATTRIBUTION.txt`. |


## 2026-11-30 — Chat attachments and encrypted API-key vault

| Source | License / free-tier notes | Use in JARVIS |
|---|---|---|
| [Cloudflare Workers AI — Moondream 3.1 model](https://developers.cloudflare.com/workers-ai/models/moondream3.1-9B-A2B/) | Cloudflare-hosted vision model; pricing is 27,273 Neurons per million input tokens and 90,909 per million output tokens. JARVIS uses the official Workers AI binding only; model weights are not redistributed. Review provider terms before changing this route. | User-selected image attachments and up to three extracted video frames per video are analyzed using `@cf/moondream/moondream3.1-9B-A2B`; no video audio analysis. |
| [Cloudflare Workers AI pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/) | Workers AI is available on Workers Free with a shared 10,000 Neurons/day free allocation; requests above the free allocation fail on Free instead of requiring a paid upgrade. | Attachment inference is included in the existing shared per-user/account Neuron budget. Vision input is conservatively budgeted at 8,192 estimated tokens per image/frame plus up to 320 output tokens; these are estimates marked `estimated_tokens`, not provider-reported usage. No paid plan or prepaid credits are configured. |

Attachment policy: files are processed only after the user selects them and confirms the SEND consent checkbox. Images are downscaled/compressed in memory; videos are reduced to up to three still frames; PDFs are rendered to up to three page previews; TXT, MD, CSV and JSON text are supported. Other binary documents are not supported. JARVIS does not persist attachment bytes in D1/R2 or cloud memory; all attachment requests are excluded from automatic memory saving. The chat UI warns against sending private, financial, password or OTP data. The Android API-key vault uses non-exportable Android Keystore AES-256-GCM keys; stored provider keys are not sent to the Worker and are not connected to provider APIs yet.


## 2026-11-30 — Video editing pipeline

| Source | License | Use in JARVIS |
|---|---|---|
| [AndroidX Media3 Transformer guide](https://developer.android.com/media/media3/transformer) | AndroidX Media3 libraries are Apache-2.0. | Local clip sequencing, H.264/AAC export, speed providers and composition. |
| [Media3 BitmapOverlay API](https://developer.android.com/reference/androidx/media3/effect/BitmapOverlay) | AndroidX Media3 / Apache-2.0. | Static title, product-name, category and per-product price overlays. |
| [Media3 HslAdjustment API](https://developer.android.com/reference/androidx/media3/effect/HslAdjustment.Builder) | AndroidX Media3 / Apache-2.0. | Local hue, saturation and lightness adjustments. |
| [Media3 Presentation API](https://developer.android.com/reference/androidx/media3/effect/Presentation) and [SpeedProvider API](https://developer.android.com/reference/androidx/media3/common/audio/SpeedProvider) | AndroidX Media3 / Apache-2.0. | 1080p aspect-ratio output and timestamp-based speed-ramp keyframes. |

No paid/commercial editing SDK, paid API, Flow automation, CapCut automation, music library or voice library was added. CI creates a short synthetic video and tone with the runner-installed FFmpeg package solely to verify the export pipeline; no third-party footage or audio is packaged.

| [Android shared media storage / MediaStore](https://developer.android.com/training/data-storage/shared/media) | Android platform API | Completed MP4 exports are published to the user-visible `Movies/JARVIS` collection on Android 10+; app-private working files remain in the app export directory. |


## 2026-11-30 — Public knowledge library

| Source | Access / licence policy | Use in JARVIS |
|---|---|---|
| [GitHub REST Search API](https://docs.github.com/en/rest/search/search?apiVersion=2022-11-28) | Unauthenticated public repository metadata; only recognized permissive SPDX licences are retained. | Search and cite public repository metadata. No source archive or private repository is downloaded. |
| [Hugging Face Hub API](https://huggingface.co/docs/hub/api) | Public model metadata; only recognized permissive licences are retained. No model weights are downloaded by the library search. | Search and cite public model-card metadata. |
| Official Android, Cloudflare, Kotlin, GitHub, Hugging Face and Python documentation links | Reference-only links; page contents are not copied into the library. | Curated public documentation index for grounded answers and prompt research. |

The library rejects unapproved hosts and incompatible/unknown licences, and applies the JARVIS safety filter to search terms and returned metadata. The Chat Worker now performs invisible on-demand searches against the official GitHub REST Search API, Hugging Face Hub API and the curated official documentation index only when a software-development topic is detected. It fetches at most two allowlisted HTTPS reference pages, does not download source archives or model weights, does not store page contents, and labels all retrieved page text as untrusted reference data. Repository/model metadata is filtered to the permissive SPDX allowlist above; official documentation is reference-only. User prompts and explicit safe corrections remain editable in Memory; no commercial AI outputs are collected and no third-party AI is automated.

| [Media3 SpeedChangeEffect](https://developer.android.com/reference/androidx/media3/effect/SpeedChangeEffect) and [Effects](https://developer.android.com/reference/androidx/media3/transformer/Effects) | AndroidX Media3 1.5.1 compatibility APIs | The editor uses the version-compatible speed effect / paired audio-video processor path; the newer `EditedMediaItem.Builder.setSpeed` API is not assumed available in the pinned 1.5.1 dependency. |


## 2026-11-30 — Single selected multilingual voice

- Selected voice: Piper Rasa Male Medium (CC-BY-4.0) is the only active TTS engine for Tamil, Tanglish and English. The English-only Kitten model/engine and language-based engine router were removed from app runtime and CI packaging.
- English words, acronyms, numbers and reviewed product/proper names are normalized to Tamil-script pronunciation text before the same Piper model synthesizes them. Original visible transcript/subtitles remain unchanged.
- Automated CI synthesizes Tamil, English and Tanglish WAV sample sets with the same model; a gate rejects unconverted Latin text in the current English/Tanglish sample corpus. WAV existence is not a human intelligibility assessment. Unknown names need lexicon review.
- No additional voice currently passes the required Tamil + English same-voice test, so no alternative voice is offered; only the verified default is selectable.
- Real POCO M3 listening/pronunciation verification remains `NEEDS-USER-TEST`; no native-English accent claim is made.

## 2026-11-30 — editing, motion, phone control and multilingual recognition research

| Source | Version | License / terms | Decision and scope |
|---|---|---|---|
| [AndroidX Media3 Transformer](https://developer.android.com/media/media3/transformer) | Existing app dependencies `1.5.1` (`media3-common`, `media3-transformer`, `media3-effect`) | Apache-2.0 | Keep as the core on-device editor/export engine; existing trim, overlays, speed ramps, HSL and 1080p export build on it. No alternate editor engine is being added. |
| [OpenCV](https://github.com/opencv/opencv) | Evaluate `4.10.0` or newer only if a required effect cannot be built with Media3 | Apache-2.0 for 4.5.0+ | Candidate for tracking, segmentation and image processing. Not integrated: native size and POCO M3 CPU/memory cost need a measured use case first. |
| [Lottie Android](https://github.com/airbnb/lottie-android) | Pin a stable release only if adopted; repository currently Apache-2.0 | Apache-2.0 | Candidate for lightweight authored vector/motion-graphic overlays. Not integrated because the orb already uses GLES2 and Media3 overlays; avoid a redundant runtime. |
| [Android AccessibilityService API](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService) | Android SDK API; no third-party runtime | Android platform API; use only for user-enabled accessibility functionality | Keep phone-control implementation on platform APIs. Screen access and interaction must be explicit, visible, user-enabled and limited by JARVIS safety gates. |
| [Tiny Malaysian STT Transducer](https://huggingface.co/Scicom-intl/Tiny-Malaysian-STT-Transducer/tree/932ac5e/streaming/320ms) | Pinned revision `932ac5e`, streaming 320 ms; 40.4M parameters, 48.7 MB int8 | Apache-2.0 | Existing on-device recognizer supports Malay, English, Mandarin, Tamil and code-switching. Model card states it does not emit a language label and reports weaker Tamil/Mandarin source coverage; CI now checks English and mixed-speech anchor words separately. |
| [sherpa-onnx Android/Kotlin APIs](https://github.com/k2-fsa/sherpa-onnx) | Existing runtime `2.0.3`, AAR SHA-256 already pinned in CI | Apache-2.0 | Keep as shared offline ASR/TTS runtime for the pinned Tamil and English voice models. |

No large speech datasets, scraped data or gated models were downloaded. No training was performed. The source register is searchable text in this repository. The Chat Worker now performs invisible on-demand research for allowlisted safe software-development topics using the official GitHub REST Search API, Hugging Face Hub API and curated official documentation index; retrieved pages are untrusted reference data and citations are shown in Chat.


The same eight public source records are seeded into the existing Cloudflare D1 `knowledge` / FTS5 index by migration `0006_open_source_research_index.sql`. The migration stores only short metadata summaries and HTTPS references (no weights or datasets), uses URL-based idempotency, and relies on the existing FTS insert trigger. It remains within the existing free-tier D1 storage footprint.

## Cloud operations and privacy controls
- Cloudflare Workers + D1 remain the only configured cloud runtime/data services; R2 is disabled and no paid service is enabled.
- `GET /v1/admin/backup` is an owner/admin-only logical export. It includes account IDs/roles, editable memories, public knowledge metadata/content, usage, redacted crash reports and audit records. It deliberately excludes email addresses, password hashes/salts, sessions, invite codes/hashes, reset tokens and raw action prompts. Responses are private and `no-store`.
- Crash reports are opt-in from the app, stored locally until the user taps Send, rate-limited, size-limited and scrubbed server-side for bearer tokens, emails, phone numbers, credential-like values and URLs.
- `GET /v1/admin/security-audit` reports table/configuration/count checks without returning secret values. `admin_audit_log` records administrative actions without storing invite codes or credentials.
- Update manifests require HTTPS release hosts, SHA-256 values and the fixed existing APK signer fingerprint `2c4916a820317c8612198239970d2fc8a7c20eb80d6cdb4bef3f905bda3575cf`. The manifest checker does not download or install APKs. Release distribution is not configured because the repository is private and no public release host/R2 bucket is enabled.
- Password change requires the current password and rotates sessions. Forgot-password delivery remains unavailable until a verified free-tier email sender/domain is configured; no reset email is sent and no reset token is printed in this build.

## 2026-12-07 — Daily open-data discovery (Part 1)

The daily collector is data_pipeline/daily_collect.py, configured by
data_pipeline/daily_sources.json and scheduled by
.github/workflows/jarvis-daily-data-collector.yml at 03:35 UTC. It searches
public Hugging Face dataset/model metadata and GitHub repository metadata for:
Tamil speech/text, Tanglish correction and command phrases, video-editing
workflows/styles, and Android phone/UI automation.

**Collection boundary:** this first stage collects candidate metadata only
(title, short public description, canonical source ID/URL, topic, declared
licence and collection timestamp). It does not download dataset rows, audio,
video, model weights, source archives, READMEs or phone data. It never uses
Google AI, paid APIs, API keys, personal accounts or private/gated sources.
Kaggle's public metadata endpoint is attempted without credentials; if it
requires authentication, the daily report records that it was unavailable.
No Kaggle credentials are requested or stored.

**Licence gate:** only MIT, Apache-2.0, BSD-2-Clause, BSD-3-Clause, ISC,
MPL-2.0, Unlicense, CC0-1.0, CC-BY-4.0 and CC-BY-SA-4.0 declarations pass.
Unknown, missing, custom, non-commercial and no-derivatives terms are rejected.
A passing declaration is a candidate signal, not a legal determination;
Kingston must review the source card/repository and attribution/share-alike
obligations before approval.

**Privacy and quality gate:** email, phone, social-handle and credential-like
patterns in titles/descriptions are rejected. Only short metadata is staged;
raw examples, comments, transcripts and user/device data are not collected.
Exact source IDs are de-duplicated. The workflow stores JSONL candidates under
data_pipeline/staging/ and a daily count/rejection/error report under
data_pipeline/reports/; those local runtime folders are git-ignored and are
uploaded as a seven-day Actions artifact for review.

Every accepted record is marked pending_kingston_approval and approved=false.
There is deliberately no promotion, model-training, Worker/D1, RAG-ingest or
app-brain write step. The previous scheduled tamil-rag-ingest and
tanglish-rag-cleanup jobs in ci-android.yml are disabled to prevent unattended
cloud writes/deletes. Fine-tuning remains a separate, manual future task after
explicit approval and a sufficiently large reviewed batch. This first stage is
metadata discovery, not a claim that full Tamil/Tanglish speech corpora or
editing examples have already been collected.
