# Kaggle phone steps — JARVIS Tamil voice notebook

1. On the phone browser, open Kaggle and sign in.
2. Download docs/voice_train_kaggle.ipynb from this repository to the phone, then in Kaggle choose Code → New Notebook → File → Import Notebook and select that .ipynb.
3. Open Add Input and attach the private dataset Jarvis-voice. Keep it private.
4. In notebook Settings, set Accelerator = GPU T4 x2 and turn Internet = On.
5. Tap Run All. Setup finds the MP3 automatically inside /kaggle/input; it does not rely on a guessed path.
6. When the transcript editor appears, tap the audio play control, correct the Tamil text box, tap Save, then Next. Repeat for every clip. Do not start training while any transcript is blank.
7. Training uses one T4 GPU, saves a checkpoint every 25 steps and resumes the latest checkpoint when the training cell is rerun in the same session.

## If the Kaggle session is close to its time limit
- After at least one checkpoint exists, add a new code cell and run:
  backup_latest_checkpoint()
- Download the generated jarvis_voice_resume_*.zip.
- In Kaggle create a new private dataset for that ZIP, attach it to the next notebook session, and run the notebook from the top. The setup cell detects the attached resume ZIP and restores its checkpoint under /kaggle/working.
- Recheck/correct transcripts if starting a fresh session. The checkpoint archive contains training state, not your private source MP3 or transcript CSV.

## Common errors
- GPU unavailable: Notebook Settings → Accelerator → GPU T4 x2; save settings and rerun from the top.
- NeMo/IndicConformer install error: stop and copy the first complete error message. Do not replace it with a paid API or a Google model.
- CUDA out of memory: change training per_device_train_batch_size from 2 to 1 and gradient_accumulation_steps from 2 to 4, then rerun the training cell using the saved checkpoint.
- Transcript typo: return to the correction screen, fix the text, tap Save, and ensure there are no blank transcript rows before training.
- Training fails: inspect /kaggle/working/training.log; keep the latest checkpoint ZIP if one exists. Do not delete previous outputs.
- ONNX export fails: keep the Hugging Face checkpoint fallback and read EXPORT_STATUS.txt. The generic HF ONNX file is not automatically sherpa-onnx compatible.

## Download output
After the final cell finishes, open Kaggle's Output panel and download JARVIS_Tamil_Voice_Export_*.zip. It contains generated model/export files, token list and 15 WAV listening samples. It deliberately excludes the source MP3 and transcript CSV.

Keep every dataset private. This is a personal, non-commercial experiment under the MMS Tamil CC-BY-NC 4.0 license. Ten minutes of data cannot guarantee good pronunciation; listen to the samples and judge them yourself.
