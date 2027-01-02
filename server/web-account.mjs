import http from 'node:http';
import {createLocalProvider,ProviderError} from './web-local-provider.mjs';
import {randomBytes,randomUUID,createHash,scrypt as scryptCb,timingSafeEqual} from 'node:crypto';
import {promisify} from 'node:util';
import {DatabaseSync} from 'node:sqlite';
import {readFileSync,mkdirSync,lstatSync,openSync,closeSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const scrypt=promisify(scryptCb), hash=s=>createHash('sha256').update(s).digest('hex');
const token=()=>randomBytes(32).toString('base64url'), id=()=>randomUUID();
const TTL=12*60*60*1000, tokenPattern=/^[A-Za-z0-9_-]{43}$/;
const csrf=t=>hash('saha-web-csrf:'+t);
const equal=(a,b)=>typeof a==='string'&&typeof b==='string'&&Buffer.byteLength(a)===Buffer.byteLength(b)&&timingSafeEqual(Buffer.from(a),Buffer.from(b));
const headers={'Cache-Control':'no-store','X-Content-Type-Options':'nosniff','Referrer-Policy':'no-referrer','X-Frame-Options':'DENY','Permissions-Policy':'camera=(), microphone=(), geolocation=()','Content-Security-Policy':"default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'; object-src 'none'"};
class HttpError extends Error{constructor(status,message){super(message);this.status=status}}
const fail=(status,msg)=>{throw new HttpError(status,msg)};
function fields(o,keys){if(!o||typeof o!=='object'||Array.isArray(o)||Object.keys(o).some(k=>!keys.includes(k)))fail(400,'Invalid request fields.');return o}
function text(v,max,min=1){if(typeof v!=='string')fail(400,'Invalid text.');const s=v.trim();if(s.length<min||s.length>max||s.includes('\0'))fail(400,'Invalid text length.');return s}
function email(v){const s=text(v,254).toLowerCase();if(!/^[a-z0-9.!#$%&'*+\/=?^_`{|}~-]+@[a-z0-9.-]+\.[a-z]{2,63}$/.test(s))fail(400,'Enter a valid email-shaped account name.');return s}
function password(v,create){if(typeof v!=='string'||!v.length||Buffer.byteLength(v)>256||v.includes('\0')||create&&v.length<12)fail(400,create?'Use a password of at least 12 characters (maximum 256 bytes).':'Invalid email or password.');return v}
function empty(){return {notes:[],shopping:[],reminders:[],chats:[]}}
const item=(v,max)=>({id:id(),text:text(v,max),createdAt:new Date().toISOString()});
function count(list,max){if(list.length>=max)fail(409,'Workspace limit reached. Remove an older item.')}
function find(list,v){if(typeof v!=='string'||!/^[a-f0-9-]{36}$/.test(v))fail(400,'Invalid record.');const i=list.findIndex(x=>x.id===v);if(i<0)fail(404,'Record not found.');return i}
function addNote(s,v){count(s.notes,300);s.notes.push({...item(v,1500),kind:'Note'})}
function addItem(s,v){count(s.shopping,300);s.shopping.push({...item(v,150),kind:'Shopping item'})}
function addReminder(s,v,time){count(s.reminders,300);s.reminders.push({...item(v,150),time,done:false})}
function newChat(s){count(s.chats,50);const c={id:id(),title:'New chat',messages:[]};s.chats.unshift(c);return c}
function dateTime(v){if(typeof v!=='string'||!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/.test(v))fail(400,'Choose a valid reminder time.');const d=new Date(v);if(!Number.isFinite(d.valueOf())||d.toISOString()!==v||d.valueOf()<=Date.now())fail(400,'Choose a future reminder time.');return v}
function command(s,q,aiEnabled=false){
 const l=q.toLowerCase();if(/^note\s+/i.test(q)){addNote(s,q.replace(/^note\s+/i,''));return 'Saved to your memories.'}
 if(/^shopping\s+/i.test(q)&&l!=='shopping list'){addItem(s,q.replace(/^shopping\s+/i,''));return 'Added to your shopping list.'}
 if(l==='shopping list')return s.shopping.length?s.shopping.slice(0,40).map(x=>x.text).join('\n'):'Your shopping list is empty.';
 if(l==='read notes')return s.notes.length?s.notes.slice(-5).map(x=>x.text).join('\n\n'):'No notes saved.';
 if(/^remind\s+/i.test(q)){addReminder(s,q.replace(/^remind\s+/i,''),null);return 'Saved an untimed plan. Use Reminders to create a dated reminder. Browser alarms are not connected.'}
 if(l==='connections')return aiEnabled?'Local AI is configured; use Ask local AI explicitly. No external services are connected.':'No external services or AI model are connected.';
 return (aiEnabled?'Choose Ask local AI to send only your message.':'No AI provider is connected.')+' Try “note …”, “shopping …”, “read notes”, or “remind …”.';
}
function action(s,a,aiEnabled=false){
 if(!a||typeof a.type!=='string')fail(400,'Invalid action.');let selectedChatId=null;
 switch(a.type){
 case 'new-chat':fields(a,['type']);selectedChatId=newChat(s).id;break;
 case 'send-message':{fields(a,['type','chatId','text']);const q=text(a.text,500),c=a.chatId===null?newChat(s):s.chats[find(s.chats,a.chatId)];if(c.messages.length>=100)fail(409,'Start a new chat.');const reply=command(s,q,aiEnabled);c.messages.push({user:true,text:q},{user:false,text:reply});if(c.messages.length===2)c.title=q.slice(0,38);selectedChatId=c.id;break}
 case 'save-note':fields(a,['type','text']);addNote(s,a.text);break;
 case 'add-shopping':fields(a,['type','text']);addItem(s,a.text);break;
 case 'add-reminder':fields(a,['type','text','time']);addReminder(s,a.text,dateTime(a.time));break;
 case 'toggle-reminder':fields(a,['type','id']);{const r=s.reminders[find(s.reminders,a.id)];r.done=!r.done;break}
 case 'remove':{fields(a,['type','kind','id']);const list=({note:s.notes,shopping:s.shopping,reminder:s.reminders,chat:s.chats})[a.kind];if(!Array.isArray(list))fail(400,'Invalid record type.');list.splice(find(list,a.id),1);break}
 default:fail(400,'Unknown action.');
 }
 const json=JSON.stringify(s);if(Buffer.byteLength(json)>262144)fail(409,'Workspace storage limit reached. Remove older items.');
 return {json,selectedChatId};
}
function privateDb(dataDir){
 const dir=path.resolve(dataDir);mkdirSync(dir,{recursive:true,mode:0o700});const d=lstatSync(dir);
 if(!d.isDirectory()||d.isSymbolicLink()||(d.mode&0o077))throw Error('Database directory must be private (0700), not a symlink.');
 const f=path.join(dir,'workspace.sqlite');try{closeSync(openSync(f,'wx',0o600))}catch(e){if(e.code!=='EEXIST')throw e}
 const st=lstatSync(f);if(!st.isFile()||st.isSymbolicLink()||(st.mode&0o077))throw Error('Database file must be private (0600), not a symlink.');
 const db=new DatabaseSync(f);db.exec('PRAGMA foreign_keys=ON; PRAGMA secure_delete=ON; PRAGMA journal_mode=WAL; PRAGMA busy_timeout=5000; CREATE TABLE IF NOT EXISTS users (id TEXT PRIMARY KEY,email TEXT UNIQUE NOT NULL,name TEXT NOT NULL,salt BLOB NOT NULL,password_hash BLOB NOT NULL); CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY,user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,expires INTEGER NOT NULL); CREATE INDEX IF NOT EXISTS sessions_expiry ON sessions(expires); CREATE TABLE IF NOT EXISTS workspaces (user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,revision INTEGER NOT NULL DEFAULT 0,data TEXT NOT NULL)');
 return db;
}
function setCookie(name,t,secure,age=TTL/1000){return name+'='+t+'; Path=/; HttpOnly; SameSite=Strict; Max-Age='+age+(secure?'; Secure':'')}
function getCookie(req,name){const values=(req.headers.cookie||'').split(';').map(s=>s.trim()).filter(s=>s.startsWith(name+'='));if(values.length!==1)return null;const t=values[0].slice(name.length+1);return tokenPattern.test(t)?t:null}
async function jsonBody(req){
 if(!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type']||''))fail(415,'JSON required.');
 if(Number(req.headers['content-length'])>8192)fail(413,'Request too large.');
 const chunks=[];let size=0;for await(const chunk of req){size+=chunk.length;if(size>8192)fail(413,'Request too large.');chunks.push(chunk)}
 try{return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)))}catch{fail(400,'Invalid JSON.')}
}
function reply(res,status,data,extra={}){const str=JSON.stringify(data);res.writeHead(status,{...headers,'Content-Type':'application/json; charset=utf-8','Content-Length':Buffer.byteLength(str),...extra});res.end(str)}
function limiter(){
 const buckets=new Map();let active=0;
 return {take(k,max){const now=Date.now(),old=buckets.get(k);if(buckets.size>4096)for(const [key,v] of buckets)if(v.until<=now)buckets.delete(key);if(!old&&buckets.size>4096)fail(429,'Too many attempts. Try again later.');const v=old&&old.until>now?old:{count:0,until:now+60000};if(v.count>=max)fail(429,'Too many attempts. Try again later.');v.count++;buckets.set(k,v)},
 async derive(pass,salt){if(active>=4)fail(429,'Authentication busy. Try again later.');active++;try{return await scrypt(pass,salt,32,{N:32768,r:8,p:1,maxmem:64*1024*1024})}finally{active--}}}
}
export function createWebApp({dataDir,origin,allowSignup=false,mode='self-hosted',localProvider=null}){
 const url=new URL(origin),secure=url.protocol==='https:';
 if(url.origin!==origin||!['self-hosted','managed'].includes(mode)||(!secure&&(url.protocol!=='http:'||!['127.0.0.1','localhost','[::1]'].includes(url.hostname))))throw Error('Set a canonical HTTPS origin, or HTTP loopback for local development.');
 const provider=localProvider===null?null:createLocalProvider(localProvider);
 const name=secure?'__Host-saha_session':'saha_session',db=privateDb(dataDir),lim=limiter(),dummySalt=randomBytes(16),dummyHash=randomBytes(32);
 const dir=path.join(path.dirname(fileURLToPath(import.meta.url)),'..','web');
 const assets=new Map([['/',{f:'account.html',mime:'text/html; charset=utf-8'}],['/account-app.js',{f:'account-app.js',mime:'application/javascript; charset=utf-8'}],['/styles.css',{f:'styles.css',mime:'text/css; charset=utf-8'}],['/account.css',{f:'account.css',mime:'text/css; charset=utf-8'}]]);
 for(const a of assets.values())a.body=readFileSync(path.join(dir,a.f));
 const config={mode,allowSignup,localAiConfigured:!!provider};
 function auth(req){const t=getCookie(req,name);if(!t)return null;const u=db.prepare('SELECT users.id,users.name,users.email FROM sessions JOIN users ON users.id=sessions.user_id WHERE token=? AND expires>?').get(hash(t),Date.now());return u?{...u,token:t}:null}
 function current(u){const row=db.prepare('SELECT revision,data FROM workspaces WHERE user_id=?').get(u.id);if(!row)throw Error('Workspace missing.');return {authenticated:true,user:{name:u.name,email:u.email},csrf:csrf(u.token),revision:row.revision,data:JSON.parse(row.data),...config}}
 function establish(req,u,res){const t=token(),now=Date.now(),old=getCookie(req,name);db.exec('BEGIN IMMEDIATE');try{db.prepare('DELETE FROM sessions WHERE expires<=?').run(now);if(old)db.prepare('DELETE FROM sessions WHERE token=?').run(hash(old));db.prepare('INSERT INTO sessions (token,user_id,expires) VALUES (?,?,?)').run(hash(t),u.id,now+TTL);db.exec('COMMIT')}catch(e){db.exec('ROLLBACK');throw e}reply(res,200,current({...u,token:t}),{'Set-Cookie':setCookie(name,t,secure)})}
 async function handle(req,res){
  if(req.headers.host!==url.host)fail(421,'Unexpected host.');
  if(typeof req.url!=='string'||!req.url.startsWith('/')||req.url.startsWith('//'))fail(400,'Invalid request path.');
  const pathname=new URL(req.url,url).pathname;
  if(req.method==='GET'&&assets.has(pathname)){const a=assets.get(pathname);res.writeHead(200,{...headers,'Content-Type':a.mime,'Content-Length':a.body.length});res.end(a.body);return}
  if(req.method==='GET'&&pathname==='/api/session'){const u=auth(req);reply(res,200,u?current(u):{authenticated:false,...config});return}
  if(!pathname.startsWith('/api/'))fail(404,'Not found.');if(req.method!=='POST')fail(405,'Method not allowed.');
  if(req.headers.origin!==origin||req.headers['x-saha-request']!=='1')fail(403,'Cross-origin or unsupported request.');
  if(pathname==='/api/signup'||pathname==='/api/login'){
   const signup=pathname==='/api/signup';if(signup&&!allowSignup)fail(403,'Account creation is disabled by the server owner.');
   lim.take('ip:'+req.socket.remoteAddress,12);
   const b=fields(await jsonBody(req),signup?['email','name','password']:['email','password']),mail=email(b.email),pass=password(b.password,signup);
   lim.take('account:'+hash(mail),6);
   if(signup){const user={id:id(),name:text(b.name,80),email:mail},salt=randomBytes(16),derived=await lim.derive(pass,salt);db.exec('BEGIN IMMEDIATE');try{if(db.prepare('INSERT OR IGNORE INTO users VALUES (?,?,?,?,?)').run(user.id,mail,user.name,salt,derived).changes!==1)fail(409,'Account could not be created. Try signing in.');db.prepare('INSERT INTO workspaces (user_id,data) VALUES (?,?)').run(user.id,JSON.stringify(empty()));db.exec('COMMIT')}catch(e){db.exec('ROLLBACK');throw e}establish(req,user,res);return}
   const u=db.prepare('SELECT id,name,email,salt,password_hash FROM users WHERE email=?').get(mail),derived=await lim.derive(pass,u?Buffer.from(u.salt):dummySalt);
   if(!timingSafeEqual(derived,u?Buffer.from(u.password_hash):dummyHash)||!u)fail(401,'Invalid email or password.');establish(req,u,res);return;
  }
  const u=auth(req);if(!u)fail(401,'Sign in required.');if(!equal(req.headers['x-saha-csrf'],csrf(u.token)))fail(403,'Invalid session request.');
  if(pathname==='/api/logout'){fields(await jsonBody(req),[]);db.prepare('DELETE FROM sessions WHERE token=?').run(hash(u.token));reply(res,200,{authenticated:false,...config},{'Set-Cookie':setCookie(name,'',secure,0)});return}
  if(pathname==='/api/export'){
   fields(await jsonBody(req),[]);const live=auth(req);if(!live||live.id!==u.id)fail(401,'Sign in required.');
   const row=db.prepare('SELECT data FROM workspaces WHERE user_id=?').get(u.id);
   if(!row)fail(401,'Sign in required.');
   reply(res,200,{format:'saha-web-workspace',version:1,exportedAt:new Date().toISOString(),workspace:JSON.parse(row.data)},{'Content-Disposition':'attachment; filename="saha-workspace.json"'});return;
  }
  if(pathname==='/api/erase'){
   const b=fields(await jsonBody(req),['scope','confirmation','password']);
   const phrase=b.scope==='workspace'?'CLEAR MY WORKSPACE':b.scope==='account'?'DELETE MY ACCOUNT':null;
   if(!phrase||b.confirmation!==phrase)fail(400,'Type the exact confirmation phrase.');
   const pass=password(b.password,false);
   lim.take('erase-ip:'+req.socket.remoteAddress,12);lim.take('erase-account:'+u.id,6);
   const credentials=db.prepare('SELECT salt,password_hash FROM users WHERE id=?').get(u.id);
   if(!credentials)fail(401,'Sign in required.');
   const derived=await lim.derive(pass,Buffer.from(credentials.salt));
   if(!timingSafeEqual(derived,Buffer.from(credentials.password_hash)))fail(403,'Password did not match. Nothing was deleted.');
   // Re-check the original session after slow password verification.
   const live=auth(req);if(!live||live.id!==u.id)fail(401,'Sign in required.');
   if(res.destroyed)return;
   db.exec('BEGIN IMMEDIATE');
   try{
    if(b.scope==='account'){
     if(db.prepare('DELETE FROM users WHERE id=?').run(u.id).changes!==1)fail(401,'Sign in required.');
     // Foreign keys cascade to workspace and every session.
    }else{
     if(db.prepare('UPDATE workspaces SET revision=revision+1,data=? WHERE user_id=?').run(JSON.stringify(empty()),u.id).changes!==1)fail(401,'Sign in required.');
     db.prepare('DELETE FROM sessions WHERE user_id=?').run(u.id);
    }
    db.exec('COMMIT');
   }catch(e){db.exec('ROLLBACK');throw e}
   reply(res,200,{authenticated:false,erased:b.scope,...config},{'Set-Cookie':setCookie(name,'',secure,0)});return;
  }
  if(pathname==='/api/action'){
   const b=fields(await jsonBody(req),['revision','action']),fresh=auth(req);if(!fresh||fresh.id!==u.id)fail(401,'Sign in required.');
   if(!Number.isSafeInteger(b.revision)||b.revision<0)fail(400,'Invalid revision.');
   const row=db.prepare('SELECT revision,data FROM workspaces WHERE user_id=?').get(u.id);
   if(b.revision!==row.revision)fail(409,'Workspace changed in another tab. Refresh before retrying.');
   let json,selectedChatId;
   if(b.action?.type==='ask-local-ai'){
    if(!provider)fail(503,'No AI provider is connected.');
    const a=fields(b.action,['type','chatId','text']),q=text(a.text,500),s=JSON.parse(row.data),c=a.chatId===null?newChat(s):s.chats[find(s.chats,a.chatId)];
    if(c.messages.length>=100)fail(409,'Start a new chat.');
    lim.take('ai:'+u.id,6);
    const controller=new AbortController(),cancel=()=>controller.abort();res.once('close',cancel);
    let answer;try{answer=await provider(q,controller.signal)}finally{res.off('close',cancel)}
    if(controller.signal.aborted||res.destroyed)return;
    const live=auth(req);if(!live||live.id!==u.id)fail(401,'Sign in required.');
    c.messages.push({user:true,text:q},{user:false,text:answer.text,source:'local-ai',truncated:answer.truncated});if(c.messages.length===2)c.title=q.slice(0,38);selectedChatId=c.id;
    json=JSON.stringify(s);if(Buffer.byteLength(json)>262144)fail(409,'Workspace storage limit reached. Remove older items.');
   }else ({json,selectedChatId}=action(JSON.parse(row.data),b.action,!!provider));
   if(db.prepare('UPDATE workspaces SET revision=revision+1,data=? WHERE user_id=? AND revision=?').run(json,u.id,row.revision).changes!==1)fail(409,'Workspace changed. Refresh before retrying.');
   reply(res,200,{...current(fresh),selectedChatId});return;
  }
  fail(404,'Not found.');
 }
 const server=http.createServer((req,res)=>handle(req,res).catch(e=>{if(!res.headersSent&&!res.destroyed)reply(res,(e instanceof HttpError||e instanceof ProviderError)?e.status:500,{error:(e instanceof HttpError||e instanceof ProviderError)?e.message:'Server error.'});else res.destroy()}));
 server.requestTimeout=15000;server.headersTimeout=10000;server.keepAliveTimeout=5000;server.maxHeadersCount=50;
 server.once('close',()=>db.close());return server;
}
if(process.argv[1]&&path.resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 process.umask(0o077);
 const host=process.env.SAHA_WEB_HOST||'127.0.0.1',port=Number(process.env.SAHA_WEB_PORT||8080),origin=process.env.SAHA_WEB_ORIGIN||'http://127.0.0.1:'+port;
 if(!['127.0.0.1','::1'].includes(host)||!Number.isInteger(port)||port<1||port>65535)throw Error('Bind loopback only; configure a separate HTTPS proxy for remote access.');
 createWebApp({dataDir:process.env.SAHA_WEB_DATA_DIR||path.resolve('saha-web-data'),origin,mode:process.env.SAHA_WEB_MODE||'self-hosted',allowSignup:process.env.SAHA_WEB_ALLOW_SIGNUP==='true',localProvider:process.env.SAHA_WEB_LOCAL_AI==='true'?{port:Number(process.env.SAHA_WEB_LOCAL_AI_PORT||8081),model:process.env.SAHA_WEB_LOCAL_AI_MODEL}:null}).listen(port,host,()=>console.log('Saha web server listening on '+origin));
}
