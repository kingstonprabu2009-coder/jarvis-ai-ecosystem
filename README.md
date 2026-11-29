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
