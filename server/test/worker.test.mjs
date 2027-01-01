import test from "node:test";
import assert from "node:assert/strict";
import worker,{DailyQuota} from "../worker.mjs";
const secret="test-only-secret-not-a-deployment-key";
const sample={model:"test-model",messages:[{role:"user",content:"hello"}],max_tokens:32,stream:false};
function req(body=sample, token=secret, path="/v1/chat/completions"){
  return new Request("https://saha.invalid"+path,{method:"POST",headers:{authorization:"Bearer "+token,"content-type":"application/json"},body:JSON.stringify(body)});
}
function fixture(){
  let calls=0,used=0,seen;
  const env={SAHA_ENABLE_AI:"true",SAHA_OWNER_TOKEN:secret,AI_MODEL:"test-model",MAX_REQUESTS_PER_DAY:"1",
      QUOTA:{idFromName:n=>n,get:()=>({fetch:async()=>{used++;return new Response("",{status:used<=1?200:429});}})},
      AI:{run:async(model,body)=>{calls++;seen=body;return {response:"hello back"};}}};
  return {env,calls:()=>calls,used:()=>used,seen:()=>seen};
}
test("disabled by default", async()=>{const f=fixture();delete f.env.SAHA_ENABLE_AI;assert.equal((await worker.fetch(req(),f.env)).status,503);assert.equal(f.calls(),0);});
test("wrong token fails before quota and model",async()=>{const f=fixture();assert.equal((await worker.fetch(req(sample,"invalid"),f.env)).status,401);assert.equal(f.used(),0);assert.equal(f.calls(),0);});
test("single explicit question only",async()=>{const f=fixture();const r=await worker.fetch(req(),f.env);assert.equal(r.status,200);assert.equal((await r.json()).choices[0].message.content,"hello back");assert.deepEqual(f.seen(),{messages:[{role:"user",content:"hello"}],max_tokens:32});});
test("second request is blocked by quota",async()=>{const f=fixture();await worker.fetch(req(),f.env);assert.equal((await worker.fetch(req(),f.env)).status,429);assert.equal(f.calls(),1);});
test("mismatched model",async()=>{const f=fixture();assert.equal((await worker.fetch(req({...sample,model:"other"}),f.env)).status,400);assert.equal(f.calls(),0);});
test("refuse histories and tools",async()=>{const f=fixture();for(const body of [{...sample,messages:[...sample.messages,{role:"assistant",content:"history"}]},{...sample,tools:[{}]},{...sample,max_tokens:5000}])assert.equal((await worker.fetch(req(body),f.env)).status,400);assert.equal(f.used(),0);});
test("oversized text rejected",async()=>{const f=fixture();assert.equal((await worker.fetch(req({...sample,messages:[{role:"user",content:"x".repeat(9000)}]}),f.env)).status,400);assert.equal(f.calls(),0);});
test("quota store fail closed",async()=>{const f=fixture();f.env.QUOTA.get=()=>({fetch:async()=>{throw Error("broken");}});assert.equal((await worker.fetch(req(),f.env)).status,502);assert.equal(f.calls(),0);});
test("provider failure does not silently fall back",async()=>{const f=fixture();f.env.AI.run=async()=>{throw Object.assign(new Error("limit"),{status:429});};assert.equal((await worker.fetch(req(),f.env)).status,429);});
test("DailyQuota rejects second request and resets old UTC records",async()=>{
  let row={date:"2000-01-01",used:999};
  const storage={transaction:async fn=>fn({get:async()=>row,put:async(k,v)=>{row=v}})};
  const d=new DailyQuota({storage},{MAX_REQUESTS_PER_DAY:"1"});
  const r=()=>new Request("https://quota.local/consume",{method:"POST"});
  assert.equal((await d.fetch(r())).status,200);assert.equal((await d.fetch(r())).status,429);assert.equal(row.used,1);
});
