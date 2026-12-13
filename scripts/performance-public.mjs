import { readFile, writeFile, mkdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { randomUUID } from 'node:crypto';

const fields=[['nombreCompleto','Ana Ensayo Demo'],['domicilio','Calle Prueba 123'],['distrito','centro'],['taller','manualidades'],['turno','manana']];
const check=(condition,message)=>{if(!condition)throw new Error(message);};
function statistics(samples,goalMilliseconds=null) {
  const sorted=[...samples].sort((a,b)=>a-b);
  const p95=sorted.length?sorted[Math.ceil(sorted.length*.95)-1]:null;
  return {samplesMilliseconds:samples,count:samples.length,p95Milliseconds:p95,
    meanMilliseconds:sorted.length?Math.round(samples.reduce((a,b)=>a+b,0)/samples.length):null,
    goalMilliseconds,goalMet:goalMilliseconds===null?null:samples.length>=20 && p95<=goalMilliseconds};
}

/** call is paced outside the measured duration. No mutation is retried automatically. */
export async function runPerformance(call) {
  const timings={get:[],patch:[],exportGeneration:[],exportReuse:[],exportReplay:[]};
  const sessions=[];
  const report={result:'FAIL',observedAt:new Date().toISOString(),sessionsCreated:0,cleanupSucceeded:false,
    firstObservedHealthMilliseconds:null,generationCounts:[],latencies:{}};
  async function request(method,route,access,body,key) {
    const response=await call(method,route,{token:access?.token,body,key});
    check(response.status===200 || method==='POST' && route==='/sessions' && response.status===201
      || method==='DELETE' && response.status===204,`HTTP ${response.status} in ${method} ${route==='/sessions'?'/sessions':'session operation'}`);
    return response;
  }
  async function create() {
    const created=await request('POST','/sessions',null,{templateId:'taller-demo',templateVersion:'v1',inputMode:'EXAMPLE'});
    const access={id:created.body.session.sessionId,token:created.body.accessToken,revision:0,generations:0,deleted:false};
    check(typeof access.id==='string' && typeof access.token==='string','Invalid created session');
    sessions.push(access);report.sessionsCreated++;
    for(const [field,value] of fields) {
      const saved=await request('PATCH',`/sessions/${access.id}/answers/${field}`,access,
        {value,confirmed:true,expectedRevision:access.revision},randomUUID());
      check(saved.body.revision===access.revision+1,'Unexpected revision during setup');
      access.revision=saved.body.revision;
    }
    return access;
  }
  async function generate(access) {
    const key=randomUUID(),body={expectedRevision:access.revision,reviewConfirmed:true};
    const response=await request('POST',`/sessions/${access.id}/export`,access,body,key);
    check(!response.replayed,'A fresh generation must not be an idempotency replay');
    check(response.body.revision===access.revision && typeof response.body.exportId==='string','Invalid export response');
    check(response.body.exportId!==access.previousExportId,'A generation sample was reused');
    access.previousExportId=response.body.exportId;access.generations++;
    return {response,key,body};
  }
  async function dispose(access) {
    await request('DELETE',`/sessions/${access.id}`,access);access.deleted=true;
  }
  try {
    const health=await request('GET','/actuator/health');
    report.firstObservedHealthMilliseconds=health.milliseconds;
    const warmup=await create();
    await generate(warmup);
    await request('GET',`/sessions/${warmup.id}`,warmup);
    await dispose(warmup);
    for(let group=0;group<2;group++) {
      const access=await create();let last;
      for(let index=0;index<10;index++) {
        const value=`Persona ${String.fromCharCode(65+group*10+index)} Demo`;
        const patched=await request('PATCH',`/sessions/${access.id}/answers/nombreCompleto`,access,
          {value,confirmed:true,expectedRevision:access.revision},randomUUID());
        check(patched.body.revision===access.revision+1,'Unexpected measured PATCH revision');
        access.revision=patched.body.revision;timings.patch.push(patched.milliseconds);
        last=await generate(access);timings.exportGeneration.push(last.response.milliseconds);
        const snapshot=await request('GET',`/sessions/${access.id}`,access);
        check(snapshot.body.revision===access.revision && snapshot.body.answers.nombreCompleto.value===value,'GET differs from confirmed PATCH');
        timings.get.push(snapshot.milliseconds);
      }
      const reused=await request('POST',`/sessions/${access.id}/export`,access,last.body,randomUUID());
      check(reused.body.exportId===last.response.body.exportId && !reused.replayed,'Expected reuse of the current PDF');
      timings.exportReuse.push(reused.milliseconds);
      const replay=await request('POST',`/sessions/${access.id}/export`,access,last.body,last.key);
      check(replay.replayed && replay.body.exportId===last.response.body.exportId,'Expected the original idempotent export response');
      timings.exportReplay.push(replay.milliseconds);
      await dispose(access);
    }
  } catch(error) {
    // Messages contain operation/status or invariant names; never token, response body or answers.
    report.failure=error.message;
  } finally {
    for(const access of sessions) {
      if(!access.deleted) {
        try {await dispose(access);} catch {report.cleanupFailure=true;}
      }
    }
    report.cleanupSucceeded=sessions.every(access=>access.deleted);
    report.generationCounts=sessions.map(access=>access.generations);
    report.latencies={get:statistics(timings.get,2000),patch:statistics(timings.patch,2000),
      exportGeneration:statistics(timings.exportGeneration,10000),exportReuse:statistics(timings.exportReuse),exportReplay:statistics(timings.exportReplay)};
    report.result=!report.failure && report.cleanupSucceeded && ['get','patch','exportGeneration'].every(route=>report.latencies[route].goalMet)?'PASS':'FAIL';
  }
  return report;
}

async function main() {
  const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
  const outputs=JSON.parse(await readFile(path.join(root,'.local/verification/deployment-outputs.json'),'utf8'));
  const base=outputs.ApiBaseUrl;
  const parsed=new URL(base);
  check((parsed.protocol==='https:' || parsed.protocol==='http:' && ['localhost','127.0.0.1'].includes(parsed.hostname))
    && !parsed.username && !parsed.password && !parsed.search && !parsed.hash && parsed.pathname==='/api/v1','Invalid performance API base');
  let previousStart=0;
  const call=async(method,route,options)=>{
    await new Promise(resolve=>setTimeout(resolve,Math.max(0,350-(performance.now()-previousStart))));
    const headers={};
    if(options.token)headers.Authorization='Bearer '+options.token;
    if(options.key)headers['Idempotency-Key']=options.key;
    if(options.body)headers['Content-Type']='application/json';
    const start=performance.now();previousStart=start;
    const url=route==='/actuator/health'?base.replace(/\/api\/v1$/,'')+route:base+route;
    const response=await fetch(url,{method,headers,body:options.body?JSON.stringify(options.body):undefined,signal:AbortSignal.timeout(28000)});
    const body=response.status===204?null:await response.json();
    return {status:response.status,body,milliseconds:Math.round(performance.now()-start),replayed:response.headers.get('Idempotency-Replayed')==='true'};
  };
  const report=await runPerformance(call);
  report.apiBaseUrl=base;report.sourceRevision=outputs.PublishedRevision;report.requestStartGapMilliseconds=350;
  await mkdir(path.join(root,'.local/verification'),{recursive:true});
  await writeFile(path.join(root,'.local/verification/aws-performance.json'),JSON.stringify(report,null,2)+'\n');
  console.log(`${report.result}: GET/PATCH/export ${report.latencies.get.count}/${report.latencies.patch.count}/${report.latencies.exportGeneration.count}; p95 ${report.latencies.get.p95Milliseconds}/${report.latencies.patch.p95Milliseconds}/${report.latencies.exportGeneration.p95Milliseconds} ms; cleanup ${report.cleanupSucceeded}`);
  if(report.result!=='PASS')process.exitCode=1;
}
if(process.argv[1] && import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)main().catch(error=>{console.error(error.message);process.exitCode=1;});
