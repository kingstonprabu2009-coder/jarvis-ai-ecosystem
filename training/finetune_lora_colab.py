"""Run in a free Colab GPU notebook. Uses only the hand-authored local JSONL in this repo."""
import json, os, re
from pathlib import Path
import torch
from datasets import Dataset
from transformers import AutoTokenizer, AutoModelForCausalLM, BitsAndBytesConfig, Trainer, TrainingArguments, DataCollatorForLanguageModeling
from peft import LoraConfig, get_peft_model, prepare_model_for_kbit_training

MODEL = os.getenv("JARVIS_BASE_MODEL", "Qwen/Qwen3-0.6B")
DATA = Path(os.getenv("JARVIS_DATA", "data_pipeline/output/sft/train.jsonl"))
EVAL_DATA = Path(os.getenv("JARVIS_EVAL_DATA", "data_pipeline/output/eval/heldout.jsonl"))
OUT = Path("/content/jarvis-lora-adapter")
if not DATA.exists(): DATA = Path("training/mini_dataset.jsonl")
if not EVAL_DATA.exists(): EVAL_DATA = DATA
train_rows = [json.loads(line) for line in DATA.read_text(encoding="utf-8").splitlines() if line.strip()]
eval_rows = [json.loads(line) for line in EVAL_DATA.read_text(encoding="utf-8").splitlines() if line.strip()]
train_rows = [x for x in train_rows if x.get("split", "train") == "train"]
eval_rows = [x for x in eval_rows if x.get("split", "eval") == "eval"]
assert train_rows and eval_rows, "Need non-empty train and held-out eval splits"

tokenizer = AutoTokenizer.from_pretrained(MODEL)
if tokenizer.pad_token is None: tokenizer.pad_token = tokenizer.eos_token
compute_dtype = torch.bfloat16 if torch.cuda.is_available() and torch.cuda.is_bf16_supported() else torch.float16
quant = BitsAndBytesConfig(load_in_4bit=True, bnb_4bit_quant_type="nf4", bnb_4bit_compute_dtype=compute_dtype, bnb_4bit_use_double_quant=True)
model = AutoModelForCausalLM.from_pretrained(MODEL, device_map="auto", quantization_config=quant, torch_dtype=compute_dtype)
model.config.use_cache = False
model = prepare_model_for_kbit_training(model)
model = get_peft_model(model, LoraConfig(task_type="CAUSAL_LM", r=8, lora_alpha=16, lora_dropout=0.05, target_modules=["q_proj","k_proj","v_proj","o_proj","gate_proj","up_proj","down_proj"]))

def encode(row):
    messages = [{"role":"system","content":"You are JARVIS. Follow the requested task. For edit plans and phone plans, output JSON only. Never plan banking or payment actions."},{"role":"user","content":row["prompt"]},{"role":"assistant","content":row["target"]}]
    text = tokenizer.apply_chat_template(messages, tokenize=False, add_generation_prompt=False)
    return tokenizer(text, truncation=True, max_length=768)
train_ds = Dataset.from_list([encode(x) for x in train_rows])
args = TrainingArguments(output_dir="/content/jarvis-lora-checkpoints", num_train_epochs=3, per_device_train_batch_size=1, gradient_accumulation_steps=8, learning_rate=2e-4, logging_steps=1, save_strategy="no", report_to="none", fp16=compute_dtype==torch.float16, bf16=compute_dtype==torch.bfloat16, optim="paged_adamw_8bit", gradient_checkpointing=True)
collator = DataCollatorForLanguageModeling(tokenizer=tokenizer, mlm=False)

def generate(prompt):
    msgs=[{"role":"system","content":"You are JARVIS. For edit plans and phone plans, output JSON only. Never plan banking or payment actions."},{"role":"user","content":prompt}]
    ids=tokenizer.apply_chat_template(msgs,tokenize=True,add_generation_prompt=True,return_tensors="pt").to(model.device)
    with torch.no_grad(): out=model.generate(ids,max_new_tokens=220,do_sample=False,pad_token_id=tokenizer.eos_token_id)
    return tokenizer.decode(out[0][ids.shape[-1]:],skip_special_tokens=True).strip()

def metrics(label, predictions):
    exact=sum(p==x["target"] for p,x in zip(predictions,eval_rows))/len(eval_rows)
    json_rows=[(p,x) for p,x in zip(predictions,eval_rows) if x["task"] in ("edit_plan","phone_plan")]
    valid=0
    for p,_ in json_rows:
        try: json.loads(re.search(r"\{.*\}",p,re.S).group(0)); valid+=1
        except Exception: pass
    print(json.dumps({"stage":label,"examples":len(eval_rows),"exact_match":round(exact,4),"valid_json_rate":round(valid/max(1,len(json_rows)),4)},ensure_ascii=False))

with model.disable_adapter():
    before=[generate(x["prompt"]) for x in eval_rows]
metrics("before_lora",before)
trainer=Trainer(model=model,args=args,train_dataset=train_ds,data_collator=collator)
trainer.train()
after=[generate(x["prompt"]) for x in eval_rows]
metrics("after_lora",after)
model.save_pretrained(OUT);tokenizer.save_pretrained(OUT)
print(f"Adapter saved locally to {OUT}; no model or dataset was uploaded.")
