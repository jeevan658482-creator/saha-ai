import http from 'node:http';
const MAX_RESPONSE=65536, MAX_OUTPUT=6000;
export class ProviderError extends Error {constructor(status,message){super(message);this.status=status}}
const unavailable=()=>new ProviderError(502,'Local AI could not answer. Check the configured model server; no reply was saved.');
export function createLocalProvider({port,model,timeoutMs=45000,tokenLimit=512}={}){
 if(!Number.isInteger(port)||port<1||port>65535||typeof model!=='string'||!/^[a-zA-Z0-9_.:/-]{1,128}$/.test(model)||!Number.isInteger(timeoutMs)||timeoutMs<100||timeoutMs>60000||!Number.isInteger(tokenLimit)||tokenLimit<1||tokenLimit>1024)throw Error('Invalid local AI configuration.');
 let active=false;
 return async (prompt,signal)=>{
  if(typeof prompt!=='string'||prompt.length<1||prompt.length>500||Buffer.byteLength(prompt)>2000)throw new ProviderError(400,'Invalid AI prompt.');
  if(active)throw new ProviderError(429,'Local AI is busy. Try again later.');
  if(signal.aborted)throw new ProviderError(409,'Request canceled.');
  active=true;
  try{
   const body=JSON.stringify({model,messages:[{role:'user',content:prompt}],max_tokens:tokenLimit,temperature:0.2,stream:false});
   return await new Promise((resolve,reject)=>{
    let done=false,req,timer;
    const finish=(error,value)=>{if(done)return;done=true;clearTimeout(timer);signal.removeEventListener('abort',cancel);if(error){req?.destroy();reject(error)}else resolve(value)};
    const cancel=()=>finish(new ProviderError(409,'Request canceled.'));
    // Literal IPv4 loopback, fixed path, no DNS/redirect or proxy support.
    req=http.request({hostname:'127.0.0.1',port,path:'/v1/chat/completions',method:'POST',agent:false,headers:{'Content-Type':'application/json','Content-Length':Buffer.byteLength(body),Accept:'application/json','Connection':'close'}},res=>{
     if(res.statusCode!==200||!/^application\/json(?:\s*;|$)/i.test(res.headers['content-type']||'')||Number(res.headers['content-length'])>MAX_RESPONSE){res.destroy();finish(unavailable());return}
     let bytes=0;const chunks=[];
     res.on('data',chunk=>{bytes+=chunk.length;if(bytes>MAX_RESPONSE){res.destroy();finish(unavailable());return}chunks.push(chunk)});
     res.on('error',()=>finish(unavailable()));res.on('aborted',()=>finish(unavailable()));
     res.on('end',()=>{try{const x=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks))),choice=x.choices?.[0],value=choice?.message?.content;if(typeof value!=='string'||!value.trim()||value.length>MAX_OUTPUT||value.includes('\0')||choice?.message?.tool_calls||!['stop','length'].includes(choice.finish_reason))throw Error();finish(null,{text:value.trim(),truncated:choice.finish_reason==='length'})}catch{finish(unavailable())}});
    });
    req.on('error',()=>finish(unavailable()));signal.addEventListener('abort',cancel,{once:true});timer=setTimeout(()=>finish(new ProviderError(504,'Local AI timed out. No reply was saved.')),timeoutMs);
    if(signal.aborted){cancel();return}req.end(body);
   });
  }finally{active=false}
 };
}
