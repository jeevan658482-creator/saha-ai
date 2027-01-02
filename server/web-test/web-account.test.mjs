import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import path from 'node:path';
import net from 'node:net';
import http from 'node:http';
import {DatabaseSync} from 'node:sqlite';
import {createWebApp} from '../web-account.mjs';

async function port(){const s=net.createServer();await new Promise(r=>s.listen(0,'127.0.0.1',r));const p=s.address().port;await new Promise(r=>s.close(r));return p}
async function fixture(t,{signup=true,mode='self-hosted',secure=false,localProvider=null}={}){
 const dataDir=mkdtempSync(path.join(tmpdir(),'saha-web-test-'));const p=await port(),origin=(secure?'https':'http')+'://127.0.0.1:'+p,base='http://127.0.0.1:'+p;
 let server=createWebApp({dataDir,origin,allowSignup:signup,mode,localProvider});await new Promise(r=>server.listen(p,'127.0.0.1',r));
 t.after(async()=>{await new Promise(r=>server.close(r));rmSync(dataDir,{recursive:true,force:true})});
 async function req(route,body,options={}){const h={Connection:'close'};if(body!==undefined)Object.assign(h,{'Content-Type':'application/json','X-Saha-Request':'1',Origin:origin});if(options.cookie)h.Cookie=options.cookie;if(options.csrf)h['X-Saha-CSRF']=options.csrf;Object.assign(h,options.headers||{});const res=await fetch(base+route,{method:options.method||(body===undefined?'GET':'POST'),headers:h,body:body===undefined?undefined:JSON.stringify(body)});const data=route==='/'?await res.text():await res.json();return {status:res.status,data,cookie:res.headers.get('set-cookie'),headers:res.headers}}
 return {req,dataDir,base,async restart(){await new Promise(r=>server.close(r));server=createWebApp({dataDir,origin,allowSignup:signup,mode,localProvider});await new Promise(r=>server.listen(p,'127.0.0.1',r))}}
}
function opts(x){return {cookie:x.cookie.split(';')[0],csrf:x.data.csrf}}
const signup=(req,email,name='Synthetic User')=>req('/api/signup',{name,email,password:'test only strong passphrase'});
const action=(req,session,a,revision=session.data.revision)=>req('/api/action',{revision,action:a},opts(session));

test('real entry point has mandatory login, no sample account and secure headers',async t=>{
 const {req}=await fixture(t);const root=await req('/');assert.equal(root.status,200);assert.match(root.data,/account-app\.js/);assert.doesNotMatch(root.data,/src="app\.js"/);assert.equal(root.headers.get('cache-control'),'no-store');assert.match(root.headers.get('content-security-policy'),/frame-ancestors 'none'/);
 assert.deepEqual((await req('/api/session')).data,{authenticated:false,mode:'self-hosted',allowSignup:true,localAiConfigured:false});
 assert.equal((await req('/api/action',{revision:0,action:{type:'save-note',text:'blocked'}})).status,401);
 assert.equal((await req('/api/signup',{email:'test@example.invalid',name:'Test',password:'short'})).status,400);
 assert.equal((await req('/api/signup',{email:'test@example.invalid',name:'Test',password:'valid long test passphrase'},{headers:{Origin:'https://other.invalid'}})).status,403);
});
test('two accounts are isolated, durable and update through authenticated actions',async t=>{
 const f=await fixture(t),{req}=f;
 let a=await signup(req,'alice@example.invalid','<img src=x onerror=alert(1)>');let b=await signup(req,'bob@example.invalid','Bob');
 assert.equal(a.status,200);assert.equal(b.status,200);assert.match(a.cookie,/HttpOnly/);assert.match(a.cookie,/SameSite=Strict/);assert.doesNotMatch(a.cookie,/Secure/);assert.notEqual(a.data.csrf,b.data.csrf);assert.deepEqual(a.data.data,{notes:[],shopping:[],reminders:[],chats:[]});
 const ac=a.cookie;
 const change=async x=>{const result=await action(req,a,x);assert.equal(result.status,200);a={...result,cookie:ac};return a.data.selectedChatId};
 await change({type:'save-note',text:'Alice private note <script>alert(1)</script>'});const note=a.data.data.notes[0];
 await change({type:'add-shopping',text:'2 kg carrots'});
 await change({type:'add-reminder',text:'Plan',time:new Date(Date.now()+86400000).toISOString()});const rem=a.data.data.reminders[0];
 await change({type:'toggle-reminder',id:rem.id});assert.equal(a.data.data.reminders[0].done,true);
 const chat=await change({type:'new-chat'});await change({type:'send-message',chatId:chat,text:'note saved from chat'});assert.equal(a.data.data.notes.length,2);
 await change({type:'send-message',chatId:chat,text:'What is the weather?'});assert.match(a.data.data.chats[0].messages.at(-1).text,/No AI provider/);
 assert.equal((await action(req,b,{type:'remove',kind:'note',id:note.id})).status,404);
 assert.equal((await action(req,b,{type:'send-message',chatId:chat,text:'Should not work'})).status,404);
 assert.equal((await action(req,b,{type:'toggle-reminder',id:rem.id})).status,404);
 assert.equal((await req('/api/action',{revision:a.data.revision,action:{type:'save-note',text:'bad'}},{cookie:opts(a).cookie,csrf:b.data.csrf})).status,403);
 assert.equal((await req('/api/action',{revision:a.data.revision,userId:'bob',action:{type:'save-note',text:'bad'}},opts(a))).status,400);
 assert.equal((await action(req,a,{type:'save-note',text:'stale'},0)).status,409);
 assert.equal((await action(req,a,{type:'add-reminder',text:'bad',time:'invalid'})).status,400);
 assert.equal((await action(req,a,{type:'add-shopping',text:'x'.repeat(151)})).status,400);
 assert.deepEqual((await req('/api/session',undefined,opts(b))).data.data,{notes:[],shopping:[],reminders:[],chats:[]});
 await f.restart();
 const restored=await req('/api/session',undefined,opts(a));assert.equal(restored.data.data.notes[0].text,note.text);assert.equal(restored.data.data.chats[0].id,chat);assert.equal(restored.data.data.reminders[0].done,true);
 const db=new DatabaseSync(path.join(f.dataDir,'workspace.sqlite'),{readOnly:true});const row=db.prepare('SELECT salt,password_hash FROM users WHERE email=?').get('alice@example.invalid');assert.equal(row.salt.byteLength,16);assert.equal(row.password_hash.byteLength,32);assert.notEqual(Buffer.from(row.password_hash).toString(),'test only strong passphrase');const sd=db.prepare('SELECT token FROM sessions').all();assert.equal(sd.some(x=>opts(a).cookie.includes(x.token)),false);db.close();
 assert.equal((await req('/api/logout',{},opts(a))).status,200);assert.equal((await req('/api/session',undefined,opts(a))).data.authenticated,false);
 assert.equal((await action(req,a,{type:'remove',kind:'note',id:note.id})).status,401);
 const wrong=await req('/api/login',{email:'alice@example.invalid',password:'wrong password'});assert.equal(wrong.status,401);
 const relogin=await req('/api/login',{email:'ALICE@example.invalid',password:'test only strong passphrase'});assert.equal(relogin.status,200);assert.notEqual(relogin.cookie,ac);assert.equal(relogin.data.data.notes.length,2);
});
test('signup disabled by default, secure mode cookie and cross-origin/session protections',async t=>{
 const {req}=await fixture(t,{signup:false,mode:'managed'});assert.equal((await signup(req,'not-created@example.invalid')).status,403);
 assert.equal((await req('/api/login',{email:'nobody@example.invalid',password:'any long test phrase'})).status,401);
 const f=await fixture(t,{secure:true});const a=await signup(f.req,'secure@example.invalid');assert.equal(a.status,200);assert.match(a.cookie,/^__Host-saha_session=/);assert.match(a.cookie,/; Secure/);assert.match(a.cookie,/; HttpOnly/);assert.match(a.cookie,/; SameSite=Strict/);
 const op=opts(a);assert.equal((await f.req('/api/logout',{}, {...op,headers:{Origin:'https://evil.invalid'}})).status,403);
 assert.equal((await f.req('/api/logout',{}, {cookie:op.cookie})).status,403);
 assert.equal((await f.req('/api/session',undefined,{cookie:op.cookie+'; '+op.cookie})).data.authenticated,false);
 const wrongHost=await new Promise((resolve,reject)=>http.get(f.base+'/api/session',{headers:{Host:'evil.invalid'}},r=>{r.resume();r.on('end',()=>resolve(r.statusCode))}).on('error',reject));assert.equal(wrongHost,421);
});

test('explicit local AI uses only the current prompt, never personal context; isolated persistence and failure handling',async t=>{
 let seen=[],requestMode='ok',delayed;
 const model=http.createServer(async(req,res)=>{
  const chunks=[];for await(const chunk of req)chunks.push(chunk);seen.push({url:req.url,body:JSON.parse(Buffer.concat(chunks)),headers:req.headers});
  if(requestMode==='redirect'){res.writeHead(302,{Location:'http://127.0.0.1:1/evil'});res.end();return}
  if(requestMode==='oversize'){res.writeHead(200,{'Content-Type':'application/json'});res.end('x'.repeat(66000));return}
  if(requestMode==='delay'){setTimeout(()=>{if(!res.destroyed)res.end()},700).unref();return}
  if(requestMode==='race'){delayed?.();setTimeout(()=>{if(!res.destroyed){res.writeHead(200,{'Content-Type':'application/json'});res.end(JSON.stringify({choices:[{message:{content:'Fixture race reply'},finish_reason:'stop'}]}))}},200);return}
  res.writeHead(200,{'Content-Type':'application/json'});res.end(JSON.stringify({choices:[{message:{content:'Fixture output <script>alert(1)</script>'},finish_reason:'stop'}]}));
 });
 await new Promise(r=>model.listen(0,'127.0.0.1',r));t.after(()=>new Promise(r=>model.close(r)));
 const {req}=await fixture(t,{localProvider:{port:model.address().port,model:'synthetic-fixture',timeoutMs:500}});
 let a=await signup(req,'alice-ai@example.invalid'),b=await signup(req,'bob-ai@example.invalid');const cookie=a.cookie;
 assert.equal(a.data.localAiConfigured,true);
 const doA=async x=>{const result=await action(req,a,x);assert.equal(result.status,200);a={...result,cookie};return a.data.selectedChatId};
 await doA({type:'save-note',text:'synthetic private note'});
 const chat=await doA({type:'send-message',chatId:null,text:'shopping private carrots'});
 await doA({type:'send-message',chatId:chat,text:'local command only'});assert.equal(seen.length,0);
 assert.equal((await action(req,b,{type:'ask-local-ai',chatId:chat,text:'not my chat'})).status,404);
 assert.equal((await action(req,a,{type:'ask-local-ai',chatId:chat,text:'malicious',url:'https://outside.invalid'})).status,400);
 assert.equal((await req('/api/action',{revision:a.data.revision,action:{type:'ask-local-ai',chatId:chat,text:'bad csrf'}},{cookie:opts(a).cookie})).status,403);
 await doA({type:'ask-local-ai',chatId:chat,text:'Explain gravity'});
 assert.deepEqual(seen[0].body,{model:'synthetic-fixture',messages:[{role:'user',content:'Explain gravity'}],max_tokens:512,temperature:0.2,stream:false});assert.equal(seen[0].url,'/v1/chat/completions');assert.equal(seen[0].headers.cookie,undefined);
 assert.equal(a.data.data.chats[0].messages.at(-1).source,'local-ai');
 assert.match(a.data.data.chats[0].messages.at(-1).text,/Fixture output/);
 assert.equal((await req('/api/session',undefined,opts(b))).data.data.chats.length,0);
 const rev=a.data.revision;
 requestMode='redirect';assert.equal((await action(req,a,{type:'ask-local-ai',chatId:chat,text:'redirect'})).status,502);
 requestMode='oversize';assert.equal((await action(req,a,{type:'ask-local-ai',chatId:chat,text:'oversize'})).status,502);
 requestMode='delay';assert.equal((await action(req,a,{type:'ask-local-ai',chatId:chat,text:'timeout'})).status,504);
 assert.equal((await req('/api/session',undefined,opts(a))).data.revision,rev);
 requestMode='race';const requestStarted=new Promise(r=>delayed=r);
 const pending=action(req,a,{type:'ask-local-ai',chatId:chat,text:'stale'});
 await requestStarted;await doA({type:'save-note',text:'concurrent change'});assert.equal((await pending).status,409);
 requestMode='ok';await doA({type:'ask-local-ai',chatId:chat,text:'note do not execute this'});
 assert.equal(a.data.data.notes.length,2);assert.equal(a.data.data.shopping.length,1);
});
test('disabled provider never invents a response or changes the workspace',async t=>{
 const {req}=await fixture(t);const a=await signup(req,'disabled@example.invalid');
 assert.equal(a.data.localAiConfigured,false);assert.equal((await action(req,a,{type:'ask-local-ai',chatId:null,text:'test'})).status,503);
 assert.equal((await req('/api/session',undefined,opts(a))).data.revision,0);
});

test('private data export, explicit password-confirmed erase and session revocation',async t=>{
 const {req,dataDir}=await fixture(t);
 let a=await signup(req,'erase-alice@example.invalid'),b=await signup(req,'erase-bob@example.invalid');const aCookie=a.cookie;
 const pass='test only strong passphrase';
 const doA=async x=>{const r=await action(req,a,x);assert.equal(r.status,200);a={...r,cookie:aCookie}};
 await doA({type:'save-note',text:'Alice synthetic memory'});
 await doA({type:'add-shopping',text:'Alice synthetic groceries'});
 await doA({type:'add-reminder',text:'Alice synthetic plan',time:new Date(Date.now()+86400000).toISOString()});
 await doA({type:'send-message',chatId:null,text:'read notes'});
 const br=await action(req,b,{type:'save-note',text:'Bob synthetic memory'});assert.equal(br.status,200);b={...br,cookie:b.cookie};
 const exported=await req('/api/export',{},opts(a));assert.equal(exported.status,200);assert.match(exported.headers.get('content-disposition'),/attachment/);assert.equal(exported.headers.get('cache-control'),'no-store');assert.equal(exported.data.version,1);assert.deepEqual(exported.data.workspace,a.data.data);assert.deepEqual(Object.keys(exported.data).sort(),['exportedAt','format','version','workspace']);
 assert.equal((await req('/api/export',{userId:'bob'},opts(a))).status,400);
 assert.equal((await req('/api/export',{}, {cookie:opts(a).cookie,csrf:b.data.csrf})).status,403);
 assert.equal((await req('/api/export',{})).status,401);
 const second=await req('/api/login',{email:'erase-alice@example.invalid',password:pass});assert.equal(second.status,200);
 const erase=(session,scope,confirmation,password=pass,extra={})=>req('/api/erase',{scope,confirmation,password,...extra},opts(session));
 assert.equal((await erase(a,'workspace','clear')).status,400);
 assert.equal((await erase(a,'account','DELETE MY ACCOUNT','wrong password')).status,403);
 assert.equal((await erase(a,'account','DELETE MY ACCOUNT',pass,{userId:'bob'})).status,400);
 assert.equal((await req('/api/erase',{scope:'account',confirmation:'DELETE MY ACCOUNT',password:pass},{cookie:opts(a).cookie,csrf:b.data.csrf})).status,403);
 assert.deepEqual((await req('/api/export',{},opts(a))).data.workspace,a.data.data);
 const cleared=await erase(a,'workspace','CLEAR MY WORKSPACE');assert.equal(cleared.status,200);assert.equal(cleared.data.erased,'workspace');assert.match(cleared.cookie,/Max-Age=0/);
 for(const session of [a,second]){assert.equal((await req('/api/session',undefined,opts(session))).data.authenticated,false);assert.equal((await req('/api/export',{},opts(session))).status,401)}
 const login=await req('/api/login',{email:'erase-alice@example.invalid',password:pass});assert.equal(login.status,200);assert.deepEqual(login.data.data,{notes:[],shopping:[],reminders:[],chats:[]});
 const next=await action(req,login,{type:'save-note',text:'after clear'});assert.equal(next.status,200);
 const deleted=await erase(login,'account','DELETE MY ACCOUNT');assert.equal(deleted.status,200);assert.equal(deleted.data.erased,'account');
 assert.equal((await req('/api/login',{email:'erase-alice@example.invalid',password:pass})).status,401);
 assert.equal((await req('/api/session',undefined,opts(login))).data.authenticated,false);
 assert.deepEqual((await req('/api/export',{},opts(b))).data.workspace,b.data.data);
 const db=new DatabaseSync(path.join(dataDir,'workspace.sqlite'),{readOnly:true});
 assert.equal(db.prepare('SELECT count(*) n FROM users WHERE email=?').get('erase-alice@example.invalid').n,0);
 assert.equal(db.prepare('SELECT count(*) n FROM workspaces').get().n,1);
 assert.equal(db.prepare('SELECT count(*) n FROM sessions').get().n,1);db.close();
});
