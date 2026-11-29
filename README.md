# JARVIS — Independent Android AI Assistant
Original Android project using Kotlin, Jetpack Compose, an OpenGL ES holographic particle renderer, Media3 Transformer export, offline planner and SQLite memory, FastAPI brain service, invite-code account primitives, and a fail-closed banking/payment safety policy.

## Cloud-only builds
Every push to main runs .github/workflows/ci-android.yml. Python brain tests and Android unit tests/build run on GitHub-hosted Ubuntu. The workflow verifies the APK signature and publishes the JARVIS-signed-debug-APK artifact.

## Package
com.kingston.jarvis

## Backend
cd backend && python -m pip install -r requirements.txt && PYTHONPATH=. uvicorn jarvis.main:app --host 127.0.0.1 --port 8765

For owner invite issuance, set JARVIS_OWNER_EMAIL in the backend environment. Never put secrets in source control.

## Scope honesty
The app currently has a Compose shell, GPU-rendered rotating orb/particle field, local memory, task planner, safe-action gate, video source selection and Media3 export. Advanced multi-track editing, model inference, installed Tamil STT/TTS inference, cloud deployment, full account UX, update installer and reference-video reconstruction are not yet complete.
The debug APK is signed by the ephemeral GitHub runner debug keystore. Configure a private release keystore using GitHub Actions secrets for stable signed releases and update continuity.

## Step 0 research
See `STEP0_RESEARCH.md` for the model shortlist, hosting limits, Tamil speech model findings, Android editing pipeline and rendering stack. Free hosted inference is quota-limited and not guaranteed; offline mode remains the default.

## Current editor scope
The current editor exports sequential multi-clip montages and supports per-segment trim ranges through Media3 Composition. It does not yet implement multi-track overlays, transitions, speed ramps, masking, chroma key, LUT grading, stabilization, auto captions, beat sync or reference recreation.

## Safety boundary
The Android and Python safety policies block known Indian payment/banking package IDs and reject financial transaction intents. The accessibility service refuses to tap while a blocked app or credential/password screen is active. These are guardrails, not a claim that all possible financial apps or screen types are exhaustively detected; the denylist must be maintained.

## Cloud-first brain (new architecture)
The Android client now expects a Cloudflare Workers AI brain. It does not fabricate offline answers. Deploy the Worker from cloud/worker via the conditional GitHub Actions job, set the resulting HTTPS Worker URL in the app's Settings, then register the owner using the one-time bootstrap invite. The Worker uses D1 for accounts, sessions, memory, action logs and RAG documents; R2 for per-user project objects; Workers AI for cloud inference.

The optional local Qwen3.5-0.8B Q4_0 download is not bundled and remains OFF. The current APK can download the model only after an explicit tap, but local llama.cpp inference is not yet integrated; the switch is disabled until that engine is added and validated.

See training/JARVIS_Cloud_Data_and_LoRA.ipynb for the Colab pipeline. No raw datasets are committed to this repository.

## Latest verified build and setup requirements
GitHub Actions run 46238700769 passed the cloud Worker typecheck, 22 backend/data-pipeline tests, Android debug build/unit tests and APK signature verification. Its signed debug APK is published as artifact JARVIS-signed-debug-APK (artifact ID 15301655239). This is not yet a release-key-signed production APK.

Cloud deployment is deliberately gated. Set repository variable CLOUDFLARE_DEPLOY=true and add repository secrets CLOUDFLARE_API_TOKEN, CLOUDFLARE_ACCOUNT_ID, JARVIS_BOOTSTRAP_INVITE, and JARVIS_INGEST_TOKEN. The current workflow skipped deployment because these settings are absent. Never put their values in source code or chat.

For Colab, add Secrets GITHUB_TOKEN and HF_TOKEN before Run all. Optional source credentials are KAGGLE_USERNAME, KAGGLE_KEY, PEXELS_API_KEY, and PIXABAY_API_KEY. After cloud deployment, also add JARVIS_CLOUD_BRAIN_URL and JARVIS_INGEST_TOKEN to Colab Secrets for RAG upload. Training has not yet been run.


## Cloudflare deployment permission checkpoint
The new isolated resources are jarvis-cloud-brain-v2-20261129 (Worker), jarvis-brain-v2-20261129 (D1), and jarvis-projects-v2-20261129 (R2). The first deployment attempt failed before creating resources with Cloudflare API error 10000 on the D1 list endpoint. Update the existing GitHub secret CLOUDFLARE_API_TOKEN with Account D1 Edit, Workers R2 Storage Edit, Workers Scripts Edit, Account Settings Read, and Workers product Admin (needed to create a new Worker). Do not grant account-wide Admin. The next successful deploy will smoke-test /health and an authenticated real Workers AI response using the ingest secret without consuming the owner invite.
