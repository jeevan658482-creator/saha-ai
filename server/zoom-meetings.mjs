// Development adapter only. Not routed or enabled by worker.mjs.
// A future authenticated OAuth service supplies the user's scoped access token and explicit approval.
const endpoint = "https://api.zoom.us/v2/users/me/meetings";

export function participantLink(value) {
  if(typeof value!=="string" || value.length>1024 || /\s/.test(value)) return null;
  try {
    const u=new URL(value), host=u.hostname.toLowerCase();
    if(!value.startsWith("https://") || u.protocol!=="https:" || u.username || u.password || u.port || u.hash) return null;
    if(host!=="zoom.us" && !host.endsWith(".zoom.us")) return null;
    if(!/^\/j\/[0-9]{9,11}$/.test(u.pathname)) return null;
    if(u.search && !/^\?pwd=[A-Za-z0-9_%.-]{1,256}$/.test(u.search)) return null;
    // Reject normalization of noncanonical paths/ports or embedded credentials.
    if(u.href!==value) return null;
    return value;
  } catch { return null; }
}

/** One deliberate, approved scheduling operation. No automatic retries or messaging. */
export async function createApprovedMeeting({approval,accessToken,topic,startTime,durationMinutes}, fetchImpl, now=Date.now()){
  if (approval!==true) throw Error("Explicit meeting approval required");
  if(typeof fetchImpl!=="function") throw Error("Authorized transport required");
  if(typeof accessToken!=="string"||accessToken.length<8||accessToken.length>4096||/[^\x21-\x7e]/.test(accessToken))throw Error("Zoom OAuth connection required");
  if(typeof topic!=="string"||!topic.trim()||topic.length>200) throw Error("Invalid meeting topic");
  if(typeof startTime!=="string"||!/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$/.test(startTime))throw Error("Use explicit UTC date and time");
  const t=Date.parse(startTime);
  if(!Number.isFinite(t)||t<=now||new Date(t).toISOString()!==startTime.replace(/Z$/,".000Z"))throw Error("Invalid or elapsed meeting time");
  if(!Number.isInteger(durationMinutes)||durationMinutes<5||durationMinutes>120)throw Error("Use a duration from 5 to 120 minutes");
  let answer;
  try {
    answer=await fetchImpl(endpoint,{method:"POST",redirect:"error",signal:AbortSignal.timeout(15000),headers:{authorization:"Bearer "+accessToken,"content-type":"application/json"},body:JSON.stringify({
      topic:topic.trim(),type:2,start_time:startTime,duration:durationMinutes,timezone:"UTC",
      settings:{waiting_room:true,join_before_host:false,auto_recording:"none"}
    })});
  } catch { throw Error("Zoom response unavailable. Meeting outcome unknown; check Zoom before retrying."); }
  if(!answer.ok)throw Error("Zoom did not confirm meeting creation. Check Zoom before retrying.");
  let data;
  try {data=await answer.json();}catch{throw Error("Meeting may have been created; check Zoom before retrying.");}
  const join=participantLink(data?.join_url);
  if(!join)throw Error("Meeting may have been created but no valid participant join link was returned. Check Zoom.");
  // Intentionally never return, log or store the host start_url or access token.
  return {joinUrl:join};
}
