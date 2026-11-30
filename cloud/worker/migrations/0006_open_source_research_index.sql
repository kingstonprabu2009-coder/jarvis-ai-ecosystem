-- Small metadata-only index. No model weights, datasets, private data or generated AI output.
INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'Hugging Face','KittenTTS Nano 0.8 int8 English male voice','On-device English TTS model, 15M parameters and 24.4 MB int8 ONNX weights. Apache-2.0 model. JARVIS uses sherpa-onnx offline inference and male speaker ID 0. Large model files are downloaded only in CI and are not stored in D1.',CAST(strftime('%s','now') AS INTEGER),'apache-2.0','https://huggingface.co/KittenML/kitten-tts-nano-0.8-int8/tree/84781d7'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://huggingface.co/KittenML/kitten-tts-nano-0.8-int8/tree/84781d7');

INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'Hugging Face','Tiny Malaysian STT Transducer — streaming 320 ms','Pinned multilingual on-device speech recognition model for Malay, English, Mandarin, Tamil and code-switching. Apache-2.0; 40.4M parameters and 48.7 MB int8. The model does not emit language labels; JARVIS performs text-level language routing after recognition.',CAST(strftime('%s','now') AS INTEGER),'apache-2.0','https://huggingface.co/Scicom-intl/Tiny-Malaysian-STT-Transducer/tree/932ac5e/streaming/320ms'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://huggingface.co/Scicom-intl/Tiny-Malaysian-STT-Transducer/tree/932ac5e/streaming/320ms');

INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'GitHub','sherpa-onnx offline speech runtime','Pinned Android/Kotlin speech runtime version 2.0.3, Apache-2.0. Used for on-device Piper Rasa Tamil TTS, Kitten English TTS and streaming transducer ASR.',CAST(strftime('%s','now') AS INTEGER),'apache-2.0','https://github.com/k2-fsa/sherpa-onnx'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://github.com/k2-fsa/sherpa-onnx');

INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'Hugging Face','Piper Rasa Tamil male medium voice','Tamil offline TTS voice used by JARVIS. CC-BY-4.0; attribution is recorded in SOURCES.md and bundled notices. Tamil text is passed to this voice while English segments use KittenTTS.',CAST(strftime('%s','now') AS INTEGER),'cc-by-4.0','https://huggingface.co/tinisoft/piper-ta_IN-rasa_male-medium'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://huggingface.co/tinisoft/piper-ta_IN-rasa_male-medium');

INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'Official docs','AndroidX Media3 Transformer and effects','Official Android documentation for on-device video editing, effects and export. JARVIS currently uses AndroidX Media3 1.5.1. Documentation reference only; the AndroidX library code is Apache-2.0.',CAST(strftime('%s','now') AS INTEGER),'reference-only','https://developer.android.com/media/media3/transformer'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://developer.android.com/media/media3/transformer');

INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'GitHub','OpenCV computer vision library — optional candidate','Apache-2.0 for OpenCV 4.5.0 and newer. Candidate for tracking and image processing only if Media3 cannot provide a required effect. Not currently integrated; native size and POCO M3 performance must be measured first.',CAST(strftime('%s','now') AS INTEGER),'apache-2.0','https://github.com/opencv/opencv'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://github.com/opencv/opencv');

INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'GitHub','Lottie Android motion graphics — optional candidate','Apache-2.0 native animation renderer for vector motion graphics. Not currently integrated because the orb already uses GLES2 and current overlays use Media3; avoid adding a redundant runtime.',CAST(strftime('%s','now') AS INTEGER),'apache-2.0','https://github.com/airbnb/lottie-android'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://github.com/airbnb/lottie-android');

INSERT INTO knowledge(source,title,content,created_at,license,url)
SELECT 'Official docs','Android AccessibilityService API','Android platform API reference for user-enabled accessibility features. Use only with explicit user activation and the existing JARVIS safety gates; do not inspect protected financial, password or OTP screens.',CAST(strftime('%s','now') AS INTEGER),'reference-only','https://developer.android.com/reference/android/accessibilityservice/AccessibilityService'
WHERE NOT EXISTS (SELECT 1 FROM knowledge WHERE url='https://developer.android.com/reference/android/accessibilityservice/AccessibilityService');
