// Saha AI managed endpoint development scaffold. It is disabled by default.
// No deployment or model selection is included; the free account limit is a separate hard boundary.
const response = (status, data) => new Response(JSON.stringify(data), {
  status, headers: {"content-type":"application/json","cache-control":"no-store","x-content-type-options":"nosniff"}});
const fail = (status,error) => response(status,{error});
async function equal(a,b){
  const enc=new TextEncoder();
  const [x,y]=await Promise.all([crypto.subtle.digest("SHA-256",enc.encode(a)),crypto.subtle.digest("SHA-256",enc.encode(b))]);
  const aa=new Uint8Array(x),bb=new Uint8Array(y);let diff=0;for(let i=0;i<aa.length;i++)diff|=aa[i]^bb[i];return diff===0;
}
async function limitedJson(request,maxBytes){
  if(!request.body)throw new Error("missing");
  const reader=request.body.getReader();let total=0;const chunks=[];
  try{for(;;){const {done,value}=await reader.read();if(done)break;
    total+=value.byteLength;if(total>maxBytes){await reader.cancel();throw new Error("large");}chunks.push(value);}}
  finally{reader.releaseLock();}
  const bytes=new Uint8Array(total);let offset=0;
  for(const chunk of chunks){bytes.set(chunk,offset);offset+=chunk.length;}
  return JSON.parse(new TextDecoder("utf-8",{fatal:true}).decode(bytes));
}
export function validInput(body, model) {
  if(!body||typeof body!=="object"||body.model!==model||body.stream!==false||
      !Number.isInteger(body.max_tokens)||body.max_tokens<1||body.max_tokens>512)return null;
  if(!Array.isArray(body.messages)||body.messages.length!==1)return null;
  const item=body.messages[0];
  if(!item||item.role!=="user"||typeof item.content!=="string"||
      item.content.trim().length===0||item.content.length>2000)return null;
  if(body.tools||body.functions||body.tool_choice)return null;
  return {question:item.content,maxTokens:body.max_tokens};
}
export class DailyQuota {
  constructor(state,env){this.state=state;this.env=env;}
  async fetch(request){
    if(request.method!=="POST")return fail(405,"method");
    const limit=Number(this.env.MAX_REQUESTS_PER_DAY);
    if(!Number.isInteger(limit)||limit<1||limit>1000)return fail(503,"quota not configured");
    const date=new Date().toISOString().slice(0,10);
    const accepted=await this.state.storage.transaction(async tx=>{
      const previous=await tx.get("daily");
      const used=previous?.date===date?previous.used:0;
      if(used>=limit)return false;
      await tx.put("daily",{date,used:used+1});return true;
    });
    return accepted?response(200,{allowed:true}):fail(429,"daily request quota reached");
  }
}
export default {
  async fetch(request,env){
    const url=new URL(request.url);
    if(url.pathname!=="/v1/chat/completions")return fail(404,"not found");
    if(request.method!=="POST")return fail(405,"method");
    if(env.SAHA_ENABLE_AI!=="true"||!env.AI_MODEL||!env.AI||!env.QUOTA||
        typeof env.SAHA_OWNER_TOKEN!=="string"||env.SAHA_OWNER_TOKEN.length<32||
        !Number.isInteger(Number(env.MAX_REQUESTS_PER_DAY))||Number(env.MAX_REQUESTS_PER_DAY)<1||Number(env.MAX_REQUESTS_PER_DAY)>1000)
      return fail(503,"AI is not configured or enabled");
    const auth=request.headers.get("authorization");
    if(!auth?.startsWith("Bearer ")||auth.length>8192||!(await equal(auth.slice(7),env.SAHA_OWNER_TOKEN)))
      return fail(401,"unauthorized");
    if(!request.headers.get("content-type")?.toLowerCase().startsWith("application/json"))
      return fail(415,"JSON required");
    let input;
    try{input=validInput(await limitedJson(request,8192),env.AI_MODEL);}
    catch{return fail(400,"invalid request");}
    if(!input)return fail(400,"invalid model or input");
    try{
      const gate=env.QUOTA.get(env.QUOTA.idFromName("personal-account-daily"));
      const check=await gate.fetch("https://quota.local/consume",{method:"POST"});
      if(check.status===429)return fail(429,"daily free usage limit reached");
      if(!check.ok)return fail(503,"quota unavailable");
      // No automatic tool execution, no notes, no message history, no model fallback.
      const result=await env.AI.run(env.AI_MODEL,{messages:[{role:"user",content:input.question}],max_tokens:input.maxTokens});
      const answer=result?.response;
      if(typeof answer!=="string"||answer.length>32000)return fail(502,"invalid AI response");
      return response(200,{model:env.AI_MODEL,choices:[{message:{role:"assistant",content:answer}}]});
    }catch(error){
      // Some providers represent free quota exhaustion as HTTP 429 or error code 3036.
      if(error?.status===429||error?.code===3036)return fail(429,"AI free usage limit reached");
      return fail(502,"AI unavailable; no fallback");
    }
  }
};
