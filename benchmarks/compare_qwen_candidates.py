#!/usr/bin/env python3
"""English-first fixed synthetic screening; only manually provided local weights.
No network, no phone changes, no model download, no benchmark result claimed until run.
"""
import argparse, hashlib, json, pathlib, re, statistics, subprocess, tempfile, threading, time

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

CANDIDATES={
    "qwen25-15b-q3": ("58cb5c05ecef48e82961f1a2be6544145ea26136f69dddda4bbbd092f0e4b993", "chatml"),
    "qwen25-15b-q4": ("6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e", "chatml"),
    "qwen3-17b-q4": ("d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5", "qwen3-no-think"),
}
def format_prompt(question, mode):
    text='<|im_start|>system\n'+SYSTEM+'<|im_end|>\n<|im_start|>user\n'+question+'<|im_end|>\n<|im_start|>assistant\n'
    if mode=="qwen3-no-think": text+='<think>\n\n</think>\n\n'
    elif mode!="chatml": raise ValueError("Unsupported template")
    return text

def norm(s): return re.sub(r'\s+','',s.strip().lower()).rstrip('.!')

def fingerprint(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

def require_model(path, expected):
    if not path.is_file() or fingerprint(path)!=expected:
        raise ValueError("Local model missing or checksum mismatch; no model was downloaded.")

def score_answer(answer, reference, returncode):
    if reference is None: return None
    return returncode==0 and norm(answer)==norm(reference)

def evaluate(binary,model,mode,question,reference,ident):
    command=[str(binary),"-m",str(model),"-p",format_prompt(question,mode),"-n","96","-c","1280","-t","4","--temp","0","--seed","42","--no-conversation","--no-display-prompt","--simple-io"]
    start=time.monotonic()
    p=subprocess.Popen(command,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,encoding="utf-8",errors="replace")
    peak=[0]; timed_out=False
    def sample():
        while p.poll() is None:
            try:
                m=re.search(r"^VmRSS:\s+(\d+) kB",pathlib.Path(f"/proc/{p.pid}/status").read_text(),re.M)
                if m: peak[0]=max(peak[0],int(m.group(1)))
            except (FileNotFoundError,PermissionError,ProcessLookupError): break
            time.sleep(.05)
    watcher=threading.Thread(target=sample,daemon=True);watcher.start()
    try: stdout,stderr=p.communicate(timeout=240)
    except subprocess.TimeoutExpired:
        timed_out=True;p.kill();stdout,stderr=p.communicate()
    watcher.join(timeout=1)
    answer=stdout.strip().removesuffix("[end of text]").strip()
    row={"id":ident,"question":question,"reference":reference,"answer":answer,"returncode":p.returncode,
         "timeout":timed_out,"elapsed_ms":round((time.monotonic()-start)*1000),"peak_rss_kib_sampled":peak[0],
         "exact":score_answer(answer,reference,p.returncode)}
    return row,stderr

def self_test():
    assert len(prompts)==14 and sum(p[2] is not None for p in prompts)==12
    assert len({p[0] for p in prompts})==14 and len({x[0] for x in CANDIDATES.values()})==3
    assert format_prompt("question","chatml").endswith("<|im_start|>assistant\n")
    assert format_prompt("question","qwen3-no-think").endswith("<think>\n\n</think>\n\n")
    assert score_answer(" 2, 4, 7, 9. ","2,4,7,9",0) and not score_answer("43","43",1)
    assert score_answer("any",None,0) is None
    with tempfile.TemporaryDirectory() as d:
        p=pathlib.Path(d)/"synthetic";p.write_bytes(b"fixture")
        require_model(p,hashlib.sha256(b"fixture").hexdigest())
        try: require_model(p,"0"*64)
        except ValueError: pass
        else: raise AssertionError("invalid checksum accepted")
        try: require_model(pathlib.Path(d)/"absent","0"*64)
        except ValueError: pass
        else: raise AssertionError("missing model accepted")
    print("Self-test passed: prompt/template, strict scoring and checksum checks. No model was run.")

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate",choices=CANDIDATES)
    parser.add_argument("--binary",type=pathlib.Path,help="Already-built pinned local llama-completion")
    parser.add_argument("--model",type=pathlib.Path)
    parser.add_argument("--out",type=pathlib.Path,help="New output directory, never overwritten")
    parser.add_argument("--self-test",action="store_true")
    args=parser.parse_args()
    if args.self_test:
        self_test();return
    if not all((args.binary,args.model,args.out,args.candidate)): parser.error("Specify candidate, binary, model and new output directory")
    sha,mode=CANDIDATES[args.candidate];model=args.model.resolve();binary=args.binary.resolve()
    require_model(model,sha)
    if not binary.is_file(): parser.error("Missing local llama-completion binary")
    args.out.mkdir(parents=True,exist_ok=False)
    results=[]
    for ident,q,ref in prompts:
        row,stderr=evaluate(binary,model,mode,q,ref,ident)
        results.append(row)
        (args.out/(ident+".stderr")).write_text(stderr,encoding="utf-8")
        (args.out/(ident+".json")).write_text(json.dumps(row,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
        print(json.dumps(row,ensure_ascii=False),flush=True)
    report={"candidate":args.candidate,"sha256":sha,"file_bytes":model.stat().st_size,"binary_sha256":fingerprint(binary),
            "runtime_expected_commit":"2836c22f36f803f83b7bf6804f52f3d8ace96562",
            "parameters":{"threads":4,"context":1280,"new_tokens":96,"temperature":0,"seed":42,"template":mode},
            "exact":sum(r["exact"] is True for r in results),"exact_total":12,
            "failed":sum(r["returncode"]!=0 or not r["answer"] for r in results),
            "median_cold_ms":statistics.median(r["elapsed_ms"] for r in results),
            "peak_sampled_rss_kib":max(r["peak_rss_kib_sampled"] for r in results),
            "semantic_review":"Manual review required; do not infer overall accuracy from exact scores.",
            "results":results}
    (args.out/"summary.json").write_text(json.dumps(report,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")

if __name__=="__main__": main()
