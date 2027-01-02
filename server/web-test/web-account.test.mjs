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
async function fixture(t,{signup=true,mode='self-hosted',secure=false}={}){
 const dataDir=mkdtempSync(path.join(tmpdir(),'saha-web-test-'));const p=await port(),origin=(secure?'https':'http')+'://127.0.0.1:'+p,base='http://127.0.0.1:'+p;
 let server=createWebApp({dataDir,origin,allowSignup:signup,mode});await new Promise(r=>server.listen(p,'127.0.0.1',r));
 t.after(async()=>{await new Promise(r=>server.close(r));rmSync(dataDir,{recursive:true,force:true})});
 async function req(route,body,options={}){const h={Connection:'close'};if(body!==undefined)Object.assign(h,{'Content-Type':'application/json','X-Saha-Request':'1',Origin:origin});if(options.cookie)h.Cookie=options.cookie;if(options.csrf)h['X-Saha-CSRF']=options.csrf;Object.assign(h,options.headers||{});const res=await fetch(base+route,{method:options.method||(body===undefined?'GET':'POST'),headers:h,body:body===undefined?undefined:JSON.stringify(body)});const data=route==='/'?await res.text():await res.json();return {status:res.status,data,cookie:res.headers.get('set-cookie'),headers:res.headers}}
 return {req,dataDir,base,async restart(){await new Promise(r=>server.close(r));server=createWebApp({dataDir,origin,allowSignup:signup,mode});await new Promise(r=>server.listen(p,'127.0.0.1',r))}}
}
function opts(x){return {cookie:x.cookie.split(';')[0],csrf:x.data.csrf}}
const signup=(req,email,name='Synthetic User')=>req('/api/signup',{name,email,password:'test only strong passphrase'});
const action=(req,session,a,revision=session.data.revision)=>req('/api/action',{revision,action:a},opts(session));

test('real entry point has mandatory login, no sample account and secure headers',async t=>{
 const {req}=await fixture(t);const root=await req('/');assert.equal(root.status,200);assert.match(root.data,/account-app\.js/);assert.doesNotMatch(root.data,/src="app\.js"/);assert.equal(root.headers.get('cache-control'),'no-store');assert.match(root.headers.get('content-security-policy'),/frame-ancestors 'none'/);
 assert.deepEqual((await req('/api/session')).data,{authenticated:false,mode:'self-hosted',allowSignup:true});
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
