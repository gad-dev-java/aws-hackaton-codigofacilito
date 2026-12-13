import { test } from 'node:test';
import assert from 'node:assert/strict';
import { runPerformance } from '../performance-public.mjs';

function api({slowPatch=false,reuseGeneration=false,failPatch=false}={}) {
  const sessions=new Map();let sequence=0,requests=0;
  const call=async(method,route,options)=>{
    requests++;
    const response=(status,body,replayed=false,milliseconds=100)=>({status,body,replayed,milliseconds});
    if(route==='/actuator/health')return response(200,{status:'UP'});
    if(route==='/sessions') {
      const id=String(++sequence),token='DEMO_SECRET_'+id;
      sessions.set(id,{token,revision:0,generations:0,replays:new Map(),answers:{},deleted:false});
      return response(201,{accessToken:token,session:{sessionId:id}});
    }
    const id=route.split('/')[2],session=sessions.get(id);
    assert.equal(options.token,session.token);
    if(method==='DELETE'){session.deleted=true;return response(204,null);}
    if(method==='PATCH') {
      if(failPatch && sequence===2)return response(503,{});
      assert.equal(options.body.expectedRevision,session.revision);
      session.revision++;session.answers[route.split('/').at(-1)]={value:options.body.value};
      session.current=null;
      return response(200,{revision:session.revision},false,slowPatch && sequence>1?2100:100);
    }
    if(method==='GET')return response(200,{revision:session.revision,answers:session.answers});
    if(session.replays.has(options.key))return response(200,session.replays.get(options.key),true);
    if(!session.current) {
      session.generations++;assert.ok(session.generations<=10,'per-session generation quota exceeded');
      session.current={revision:session.revision,exportId:reuseGeneration?'same-id':id+'-'+session.generations};
    }
    session.replays.set(options.key,session.current);
    return response(200,session.current);
  };
  return {call,sessions,requests:()=>requests};
}
test('measures twenty fresh exports across capped sessions, separates reuse/replay and cleans all sessions',async()=>{
  const fake=api(),report=await runPerformance(fake.call);
  assert.equal(report.result,'PASS');assert.equal(report.sessionsCreated,3);
  assert.deepEqual(report.generationCounts,[1,10,10]);
  for(const route of ['get','patch','exportGeneration'])assert.equal(report.latencies[route].count,20);
  assert.equal(report.latencies.exportReuse.count,2);assert.equal(report.latencies.exportReplay.count,2);
  assert.ok([...fake.sessions.values()].every(session=>session.deleted));
  assert.ok(!JSON.stringify(report).includes('DEMO_SECRET_'));
});
test('fails a latency goal instead of reporting a passing sample count',async()=>{
  const fake=api({slowPatch:true}),report=await runPerformance(fake.call);
  assert.equal(report.result,'FAIL');assert.equal(report.latencies.patch.count,20);
  assert.equal(report.latencies.patch.goalMet,false);assert.equal(report.cleanupSucceeded,true);
});
test('does not classify reused PDF responses as generation samples',async()=>{
  const fake=api({reuseGeneration:true}),report=await runPerformance(fake.call);
  assert.equal(report.result,'FAIL');assert.match(report.failure,/generation sample was reused/);
  assert.equal(report.cleanupSucceeded,true);
});
test('stops after a failed mutation and still revokes every known session',async()=>{
  const fake=api({failPatch:true}),report=await runPerformance(fake.call);
  assert.equal(report.result,'FAIL');assert.equal(report.sessionsCreated,2);
  assert.equal(report.cleanupSucceeded,true);assert.ok(!JSON.stringify(report).includes('DEMO_SECRET_'));
});
