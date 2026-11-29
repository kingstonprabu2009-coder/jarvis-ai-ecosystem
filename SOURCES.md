# JARVIS public sources

This is a simple source list. Collection is optional, chunked, deduplicated and failure-tolerant. The pipeline does not scrape login-only sites or commit raw datasets.

## Tamil / Indic
- AI4Bharat IndicCorp — https://ai4bharat.iitm.ac.in/
- AI4Bharat IndicVoices — https://ai4bharat.iitm.ac.in/indicvoices/
- AI4Bharat IndicTrans2 — https://github.com/AI4Bharat/IndicTrans2
- Samanantar — https://github.com/AI4Bharat/samanantar
- Mozilla Common Voice — https://commonvoice.mozilla.org/
- OpenSLR — https://www.openslr.org/
- Wikimedia Tamil dumps — https://dumps.wikimedia.org/tawiki/
- Tamil Wikisource — https://ta.wikisource.org/
- Project Madurai — https://www.projectmadurai.org/

## Models / datasets / research
- Hugging Face Hub — https://huggingface.co/datasets
- Kaggle datasets — https://www.kaggle.com/datasets
- Papers with Code — https://paperswithcode.com/
- arXiv — https://arxiv.org/
- Semantic Scholar — https://www.semanticscholar.org/
- Zenodo — https://zenodo.org/
- Figshare — https://figshare.com/
- OpenML — https://www.openml.org/
- ModelScope — https://modelscope.cn/
- Ollama library — https://ollama.com/library
- Replicate — https://replicate.com/explore

## Video, motion and media
- Pexels API — https://www.pexels.com/api/
- Pixabay API — https://pixabay.com/api/docs/
- Mixkit — https://mixkit.co/
- Coverr — https://coverr.co/
- Videvo — https://www.videvo.net/
- Wikimedia Commons — https://commons.wikimedia.org/
- Internet Archive — https://archive.org/
- Unsplash — https://unsplash.com/developers
- LottieFiles — https://lottiefiles.com/
- Remotion — https://www.remotion.dev/
- Shadertoy — https://www.shadertoy.com/
- Codrops — https://tympanus.net/codrops/
- CodePen — https://codepen.io/
- Freesound — https://freesound.org/

## Android, graphics and editing references
- Android Media3 — https://developer.android.com/media/media3
- Media3 Transformer — https://developer.android.com/media/media3/transformer
- Android OpenGL ES — https://developer.android.com/develop/ui/views/graphics/opengl
- Android AGSL — https://developer.android.com/develop/ui/views/graphics/agsl
- FFmpeg documentation — https://ffmpeg.org/documentation.html
- llama.cpp Android — https://github.com/ggml-org/llama.cpp/tree/master/examples/llama.android
- AndroidWorld — https://github.com/google-research/android_world
- Android in the Wild — https://github.com/google-research/google-research/tree/master/android_in_the_wild
- Rico UI dataset — https://interactionmining.org/rico
- Stack Exchange data dump — https://archive.org/details/stackexchange
- Common Crawl — https://commoncrawl.org/
- Cloudflare Workers AI model catalog — https://developers.cloudflare.com/workers-ai/models/
- Cloudflare Workers AI pricing — https://developers.cloudflare.com/workers-ai/platform/pricing/
- Cloudflare Workers plan limits — https://developers.cloudflare.com/workers/platform/limits/
- Cloudflare D1 limits — https://developers.cloudflare.com/d1/platform/limits/
- Cloudflare R2 pricing — https://developers.cloudflare.com/r2/pricing/
- Qwen3.5-0.8B GGUF — https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF
- llama.cpp Android — https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md

## JARVIS Tamil / Tanglish RAG corpus (actually used)
- **Mozhi AI Tamil Corpus** — https://huggingface.co/datasets/mozhi-ai/tamil-corpus — CC BY-SA 4.0 dataset card; used as public Tamil text.
- **Tanglish-Corpus-185k** — https://huggingface.co/datasets/vishnu-n/Tanglish-Corpus-185k — CC BY 4.0 dataset card; public romanized Tamil-English sentences. Obvious email addresses, phone-number patterns, URLs and social handles are excluded before indexing.
- **Tamil Wikipedia** — https://dumps.wikimedia.org/tawiki/ — Wikimedia text licensing applies (CC BY-SA / GFDL); listed as a future/optional source, not ingested by this run.
- **Tamil Wikisource** — https://ta.wikisource.org/ — works must be public domain or CC BY-SA; only works with an explicit compatible source license may be used.

Only source-authored corpus text is collected. The pipeline does not call any LLM, create synthetic answers, or use ChatGPT/Claude/commercial-AI outputs. No login-only or gated dataset is configured.
