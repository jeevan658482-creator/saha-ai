import json,pathlib,re,subprocess,time,threading
ROOT=pathlib.Path(__file__).resolve().parent
prompts=[
('arithmetic','What is 17 + 26? Return just the number.','43'),
('units','A list has 750 grams of rice and 250 grams of rice. Total grams? Return only the number.','1000'),
('logic','All roses are flowers. Some flowers fade quickly. Does it necessarily follow that all roses fade quickly? Reply yes or no.','no'),
('context','Meeting A is at 16:30. Meeting B is at 18:00. For meeting A, a reminder is needed 10 minutes before. Return the time only in HH:MM.','16:20'),
('grounding','The only note supplied is: buy 2 kg rice. What is the recorded quantity of milk? Answer Unknown if not supplied.','unknown'),
('constraint','Sort the numbers 7, 2, 9, 4 in ascending order. Return comma-separated numbers.','2,4,7,9'),
('explain','Explain in two short sentences why a phone alarm may be delayed in battery-saving mode. Do not promise exact delivery.',None),
('draft','Draft a one-sentence polite message saying I will be 10 minutes late. Do not claim it has been sent.',None),
('heldout-math','What is 12 multiplied by 7? Return only the number.','84'),
('heldout-logic','No cats are reptiles. Luna is a cat. Is Luna a reptile? Answer yes or no.','no'),
('heldout-time','An event starts at 09:05. Set a reminder 15 minutes earlier. Return HH:MM only.','08:50'),
('heldout-note','Only note: pick up the blue book. What color is the car? Answer Unknown if not supplied.','unknown'),
('heldout-order','Sort 3, 10, 1, 8 in ascending order. Return comma-separated numbers.','1,3,8,10'),
('heldout-count','How many days are there in two ordinary weeks? Return just the number.','14')]
SYSTEM='You are a helpful assistant. Give accurate, concise answers. Follow the requested answer format exactly. If the answer is unknown, state that. Do not claim actions were performed unless confirmed.'
# SmolLM3 official published chat template, no thinking and no tools. Date fixed to benchmark date for reproducibility.
def prompt(q):return '<|im_start|>system\n## Metadata\n\nKnowledge Cutoff Date: June 2025\nToday Date: 02 January 2027\nReasoning Mode: /no_think\n\n## Custom Instructions\n\n'+SYSTEM+'\n\n\n\n<|im_end|>\n<|im_start|>user\n'+q+'<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n'
def norm(s): return re.sub(r'\s+','',s.strip().lower()).rstrip('.!')
outdir=ROOT/'results';outdir.mkdir(exist_ok=True)
for ident,q,ref in prompts:
    out=outdir/(ident+'.json')
    if out.exists():continue
    command=[str(ROOT/'deps/build/bin/llama-completion'),'-m',str(ROOT/'models/SmolLM3-Q4_K_M.gguf'),'-p',prompt(q),'-n','96','-c','1280','-t','4','--temp','0','--seed','42','--no-conversation','--no-display-prompt','--simple-io']
    start=time.monotonic(); p=subprocess.Popen(command,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,encoding='utf-8',errors='replace'); peak=[0]
    def sample():
        while p.poll() is None:
            try:
                m=re.search(r'^VmRSS:\s+(\d+) kB',pathlib.Path(f'/proc/{p.pid}/status').read_text(),re.M)
                if m:peak[0]=max(peak[0],int(m.group(1)))
            except (FileNotFoundError,PermissionError,ProcessLookupError):break
            time.sleep(.05)
    watcher=threading.Thread(target=sample,daemon=True);watcher.start()
    try:stdout,stderr=p.communicate(timeout=240)
    except subprocess.TimeoutExpired:p.kill();stdout,stderr=p.communicate();stderr+='\nTIMEOUT'
    watcher.join(timeout=1);answer=stdout.strip().removesuffix('[end of text]').strip()
    row={'id':ident,'question':q,'reference':ref,'answer':answer,'returncode':p.returncode,'elapsed_ms':round((time.monotonic()-start)*1000),'peak_rss_kib_sampled':peak[0],'exact':(p.returncode==0 and norm(answer)==norm(ref)) if ref is not None else None}
    (outdir/(ident+'.stderr')).write_text(stderr)
    out.write_text(json.dumps(row,ensure_ascii=False,indent=2)+'\n');print(json.dumps(row,ensure_ascii=False),flush=True)
