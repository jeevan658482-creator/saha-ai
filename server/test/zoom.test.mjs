import test from "node:test";
import assert from "node:assert/strict";
import {createApprovedMeeting,participantLink} from "../zoom-meetings.mjs";
const valid="https://us02web.zoom.us/j/12345678901?pwd=sample";
const fake={approval:true,accessToken:"mock-only-token",topic:"Class discussion",startTime:"2027-01-02T09:00:00Z",durationMinutes:30};
const now=Date.parse("2027-01-01T00:00:00Z");
test("valid participant link",()=>assert.equal(participantLink(valid),valid));
test("reject host URL and misleading domains",()=>{
  for(const s of ["https://zoom.us/s/12345678901?zak=secret","https://zoom.us.evil.test/j/12345678901","https://evil.test@zoom.us/j/12345678901","http://zoom.us/j/12345678901","https://zoom.us:443/j/12345678901","https://zoom.us/j/12345678901?zak=secret","https://zoom.us/j/12345678901?pwd=ok&redirect=bad","https://zoom.us/j/12345678901#secret"])
    assert.equal(participantLink(s),null);
});
test("approved call uses one fixed Zoom endpoint, returns only participant link",async()=>{
  let calls=0;
  const response=await createApprovedMeeting(fake,async(url,init)=>{
    calls++;assert.equal(url,"https://api.zoom.us/v2/users/me/meetings");assert.equal(init.redirect,"error");
    assert.equal(init.headers.authorization,"Bearer mock-only-token");
    const body=JSON.parse(init.body);assert.equal(body.type,2);assert.equal(body.start_time,fake.startTime);assert.equal(body.settings.waiting_room,true);assert.equal(body.settings.join_before_host,false);assert.equal(body.settings.auto_recording,"none");
    return Response.json({join_url:valid,start_url:"secret-host-url",id:12345678901});
  },now);
  assert.deepEqual(response,{joinUrl:valid});assert.equal(calls,1);
});
test("no approval or absent connection means no network",async()=>{
  let calls=0;
  const transport=()=>{calls++;throw Error("should not call");};
  for(const change of [{approval:false},{accessToken:""},{startTime:"2027-02-30T09:00:00Z"},{startTime:"2026-01-01T09:00:00Z"},{durationMinutes:0},{topic:""}])
    await assert.rejects(createApprovedMeeting({...fake,...change},transport,now));
  assert.equal(calls,0);
});
test("failure not retried; no secret exposed",async()=>{
  let calls=0;
  await assert.rejects(createApprovedMeeting(fake,()=>{calls++;throw Error("secret");},now),/outcome unknown/);
  assert.equal(calls,1);
});
test("reject unsafe provider response and don't expose start URL",async()=>{
  await assert.rejects(createApprovedMeeting(fake,async()=>Response.json({join_url:"https://notzoom.example/j/12345678901",start_url:"host-secret"}),now),/no valid participant join link/);
});
