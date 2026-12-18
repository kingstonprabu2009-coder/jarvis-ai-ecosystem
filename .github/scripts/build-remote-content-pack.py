#!/usr/bin/env python3
"""Build a versioned, data-only JARVIS remote content bundle and SHA-256 manifest."""
import hashlib, json, pathlib, zipfile
ROOT = pathlib.Path(__file__).resolve().parents[2]
CONTENT = ROOT / "remote-content"
UPDATES = ROOT / "updates"
MANIFEST = UPDATES / "content-manifest.json"
ARCHIVE = UPDATES / "content-pack.zip"
ALLOWED = {".json", ".txt", ".md", ".png", ".webp"}
files = sorted(p for p in CONTENT.rglob("*") if p.is_file())
if not files:
    raise SystemExit("remote-content is empty")
for path in files:
    if path.suffix.lower() not in ALLOWED:
        raise SystemExit(f"unsupported executable/asset type: {path.relative_to(CONTENT)}")
previous = 0
if MANIFEST.exists():
    try: previous = int(json.loads(MANIFEST.read_text()).get("version", 0))
    except Exception: previous = 0
version = previous + 1
UPDATES.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(ARCHIVE, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as bundle:
    for path in files:
        bundle.write(path, path.relative_to(CONTENT).as_posix())
digest = hashlib.sha256(ARCHIVE.read_bytes()).hexdigest()
manifest = {
    "version": version,
    "bundle_url": "https://raw.githubusercontent.com/kingstonprabu2009-coder/jarvis-ai-ecosystem/ui-auth-cloud-smoke/updates/content-pack.zip",
    "bundle_sha256": digest,
    "notes": f"JARVIS remote data pack v{version}"
}
MANIFEST.write_text(json.dumps(manifest, indent=2) + "\n")
print(f"Built content pack v{version}: {len(files)} files, sha256={digest}")
