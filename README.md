# JARVIS — Independent AI Ecosystem

A new, independently designed personal AI system. This repository has its own Git history, backend, database schema, Android application identity, CI, and release process.

## Non-reuse boundary

This project does not use OpenDroid, the previous JARVIS project, FutureStick's application identity/architecture, or copied third-party JARVIS implementations. The source tree is authored specifically for this repository.

## Development sequence

1. Architecture and threat model (`docs/ARCHITECTURE.md`, `docs/SECURITY.md`).
2. Central Brain core: context assembly, policy/permission gates, planning, tool registry, model routing, memory interfaces.
3. Persistent storage and authenticated cloud API.
4. Sandboxed agent execution and audited file/project tools.
5. Cloud integration and acceptance tests.
6. Original Android control center and voice integration.
7. CI, signing, reproducible APK release, device verification.

## Status

- [x] Independent private GitHub repository created.
- [x] Initial architecture documented.
- [ ] Brain implementation and tests.
- [ ] Cloud persistence, authentication, and isolation tests.
- [ ] Agent/file-editing tests.
- [ ] Android app and voice integration.
- [ ] Signed APK and on-device verification.

No deployment or release is claimed until its acceptance tests pass.
