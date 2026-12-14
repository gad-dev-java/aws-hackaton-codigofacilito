import {test} from 'node:test';
import assert from 'node:assert/strict';
import {publishProtocol,DRAIN_MILLISECONDS} from '../deployment-protocol.mjs';
import {invalidatePendingDocuments} from '../drain-documents.mjs';
function setup(){
  const log=[];let clock=0;
  const ports={now:()=>clock,save:async()=>{},verifyArtifact:async()=>({result:'PASS',featureSet:['001','002'],sourceRevision:'a'.repeat(40)}),
    current:async()=>({sourceRevision:'b'.repeat(40),hasWorker:false}),prepare:async enabled=>{log.push('prepare:'+enabled);return enabled?'enabled-cs':'disabled-cs';},
    auditChangeSet:async(name,phase)=>{log.push('audit-cs:'+phase);return {result:'CHANGESET_PASS'};},
    review:async()=>({result:'PASS',sourceRevision:'a'.repeat(40),review:{approved:true},guide:{items:Array(6).fill({})},provenance:'AWS_RELEASE_PREPARATION'}),
    pause:async()=>{log.push('pause');},assertLock:async()=>{},disableEvents:async()=>{log.push('disable-events');},
    wait:async ms=>{log.push('wait:'+ms);clock+=ms;},invalidatePending:async()=>{log.push('drain');return {invalidated:1,liveLeases:0};},
    execute:async name=>{log.push('execute:'+name);},waitStack:async()=>{},
    audit:async disabled=>{log.push('audit:'+disabled);return {result:disabled?'STAGED_PASS':'PASS'};},
    publishAssets:async()=>{log.push('assets');},publishWeb:async()=>{log.push('web');},verifyWeb:async()=>{},
    resume:async()=>{log.push('resume');},keepPaused:async()=>{log.push('keep-paused');}};
  return {ports,log,record:{}};
}
test('publishes compatible functions before enabling notifications and resumes only after final audit',async()=>{
  const {ports,log,record}=setup();
  await publishProtocol('Prepare',record,ports);assert.equal(record.phase,'PREPARED');assert.ok(!log.includes('pause'));
  await publishProtocol('Apply',record,ports);assert.equal(record.phase,'STAGED');assert.equal(record.paused,true);
  assert.ok(log.indexOf('wait:'+DRAIN_MILLISECONDS)<log.indexOf('execute:disabled-cs'));
  assert.ok(log.indexOf('audit:true')<log.indexOf('prepare:true'));assert.ok(!log.includes('resume'));
  await publishProtocol('Enable',record,ports);assert.equal(record.phase,'LIVE');assert.equal(record.paused,false);
  assert.ok(log.indexOf('execute:enabled-cs')<log.indexOf('resume'));assert.ok(record.everLive);
});
test('a failed staged audit keeps mutations paused and never enables the worker',async()=>{
  const {ports,log,record}=setup();await publishProtocol('Prepare',record,ports);
  ports.audit=async()=>({result:'FAIL'});
  await assert.rejects(()=>publishProtocol('Apply',record,ports),/COMPATIBLE_FUNCTIONS/);
  assert.equal(record.paused,true);assert.ok(log.includes('keep-paused'));assert.ok(!log.includes('prepare:true'));assert.ok(!log.includes('resume'));
});
test('review, lease and artifact failures cannot be silently bypassed',async()=>{
  for(const scenario of ['review','lease','artifact']){
    const {ports,log,record}=setup();await publishProtocol('Prepare',record,ports);
    if(scenario==='review')ports.review=async()=>({result:'PASS',review:{approved:false}});
    if(scenario==='lease')ports.invalidatePending=async()=>({liveLeases:1});
    if(scenario==='artifact')ports.verifyArtifact=async()=>({result:'CANDIDATE_PASS',featureSet:['001','002']});
    await assert.rejects(()=>publishProtocol('Apply',record,ports));assert.ok(!log.includes('execute:disabled-cs'));assert.ok(!log.includes('resume'));
  }
});
test('publishing the already verified revision is read-only and idempotent',async()=>{
  const {ports,log,record}=setup();ports.current=async()=>({sourceRevision:'a'.repeat(40),hasWorker:true});
  await publishProtocol('Prepare',record,ports);assert.equal(record.phase,'LIVE');assert.ok(!log.includes('pause'));assert.ok(!log.some(i=>i.startsWith('prepare:')));
});
test('recovery after a live candidate reuses approved code, pauses and drains again',async()=>{
  const {ports,log,record}=setup();Object.assign(record,{sourceRevision:'a'.repeat(40),everLive:true,phase:'LIVE'});
  await publishProtocol('Recover',record,ports);assert.equal(record.phase,'STAGED');assert.equal(record.paused,true);
  assert.ok(log.includes('pause'));assert.ok(log.includes('drain'));assert.ok(!log.includes('resume'));
});
test('drain writes partial DOC/META updates with CAS, keeps counters/answers/TTL and skips live leases',async()=>{
  const values=value=>({S:value}),calls=[];let scan=0;
  const meta={accessState:values('ACTIVE'),expiresAt:{N:'9999999999'},inputMode:values('UPLOAD'),activeDocument:{M:{documentId:values('doc')}},
    stateVersion:{N:'4'},updatedAt:values('2026-01-01T00:00:00Z')};
  const doc={PK:values('SESSION#own'),SK:values('DOC#doc'),documentId:values('doc'),status:values('ANALYZING'),
    updatedAt:values('2026-01-01T00:00:00Z'),original:{M:{versionId:values('source')}}};
  const aws=async args=>{
    if(args.includes('scan'))return ++scan===1?{Items:[doc],LastEvaluatedKey:{PK:values('last'),SK:values('last')}}:{Items:[{...doc,leaseUntil:values('2099-01-01T00:00:00Z')}]};
    if(args.includes('get-item'))return JSON.parse(args[args.indexOf('--key')+1]).PK.S==='CONTROL#DEMO'?{Item:{enabled:{BOOL:false}}}:{Item:meta};
    calls.push(JSON.parse(args[args.indexOf('--transact-items')+1]));return {};
  };
  const result=await invalidatePendingDocuments(aws,'test-table',{now:()=>Date.parse('2026-12-14T00:00:00Z')});
  assert.equal(result.invalidated,1);assert.equal(result.liveLeases,1);assert.equal(calls[0].length,2);
  const update=calls[0][1].Update;assert.match(update.ConditionExpression,/stateVersion=:old/);
  assert.doesNotMatch(update.UpdateExpression,/answers|usage|expiresAt|revision|export/);
});
