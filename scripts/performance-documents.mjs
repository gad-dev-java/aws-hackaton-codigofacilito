import {readFile,writeFile} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {runPerformance} from './performance-public.mjs';
import {fixture,makeTransport,runCase,statistics,check,pause,create,verifyToolProvenance} from './document-toolkit.mjs';
export async function runDocumentPerformance(transport,file,{samples=20,...timers}={}){
  check(Number.isInteger(samples) && samples>=20 && samples<=30,'SAMPLE_BOUNDS');
  const cases=[];let sessionsCreated=0;
  for(let i=0;i<samples;){
    const access=await create(transport),group=[];sessionsCreated++;
    try{
      for(let j=0;j<3 && i<samples;j++,i++){
        const observed=await runCase(transport,file,{...timers,existing:access,keepSession:true});
        cases.push(observed);group.push(observed);if(observed.result!=='PASS'){i=samples;break;}
      }
    }finally{
      let revoked=false;try{revoked=(await transport.call('DELETE','/sessions/'+access.id,{access})).status===204;}catch{}
      for(const observed of group){observed.revoked=revoked;if(!revoked)observed.result='FAIL';}
    }
    if(group.some(c=>c.result!=='PASS'))break;
  }
  const passed=cases.filter(c=>c.result==='PASS');
  const latency=statistics(passed.map(c=>c.acceptedToTerminalMilliseconds),45000);
  return {result:passed.length===samples && latency.goalMet?'PASS':'FAIL',sampleCount:samples,sessionsCreated,failedCount:cases.length-passed.length,notAttemptedCount:samples-cases.length,
    latency,cases,coldWarmClassification:'PENDING_WORKER_REPORT_CORRELATION',cacheClassification:'PENDING_WORKER_LOG_CORRELATION',
    observedAt:new Date().toISOString()};
}
export function correlateWorkerLogs(events,cases){
  const streams=new Map(),reports=new Map(),documents=new Map();
  for(const event of [...events].sort((a,b)=>a.timestamp-b.timestamp)){
    const stream=event.logStreamName,message=event.message??'';
    const start=message.match(/START RequestId:\s*([a-f0-9-]+)/);
    if(start)streams.set(stream,start[1]);
    const finished=message.match(/document_job_finished documentId=([a-f0-9-]+) status=READY cacheHit=(true|false)/);
    if(finished && streams.has(stream))documents.set(finished[1],{requestId:streams.get(stream),cacheHit:finished[2]==='true'});
    const report=message.match(/REPORT RequestId:\s*([a-f0-9-]+).*?Duration:\s*([0-9.]+) ms/s);
    if(report){const init=message.match(/Init Duration:\s*([0-9.]+) ms/);reports.set(report[1],{lambdaMilliseconds:Number(report[2]),
      cold:init!==null,initMilliseconds:init?Number(init[1]):null});}
  }
  const samples=cases.map(sample=>{
    const doc=documents.get(sample.documentId),report=doc?reports.get(doc.requestId):null;
    return {documentId:sample.documentId,observed:!!report,cacheHit:doc?.cacheHit??null,cold:report?.cold??null,
      lambdaMilliseconds:report?.lambdaMilliseconds??null,initMilliseconds:report?.initMilliseconds??null};
  });
  return {samples,complete:samples.every(s=>s.observed),coldCount:samples.filter(s=>s.cold===true).length,
    warmCount:samples.filter(s=>s.cold===false).length,unknownCount:samples.filter(s=>s.cold===null).length,
    cacheHitCount:samples.filter(s=>s.cacheHit===true).length};
}
async function main(){
  const args=process.argv.slice(2);check(args.length===6 && args[0]==='--outputs' && args[2]==='--output' && args[4]==='--guide-review','ARGUMENTS');
  const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..'),outputs=JSON.parse(await readFile(args[1],'utf8'));
  await verifyToolProvenance(root,outputs);
  check(/^[A-Za-z0-9-_]{1,64}$/.test(outputs.DocumentFunctionName??''),'WORKER_IDENTITY');
  const transport=makeTransport(outputs),aws=promisify(execFile);
  const invoke=async parameters=>{
    const result=await aws('aws',[...parameters,'--profile','hackaton-aws-codigo-facilito','--region','us-east-2','--output','json','--no-cli-pager'],
      {maxBuffer:16*1024*1024,timeout:60000,windowsHide:true});return JSON.parse(result.stdout);
  };
  const control=()=>invoke(['dynamodb','get-item','--table-name',outputs.SessionTableName,'--key',JSON.stringify({PK:{S:'CONTROL#DEMO'},SK:{S:'LIMITS'}}),'--consistent-read']);
  const guideReview=JSON.parse(await readFile(path.resolve(args[5]),'utf8'));
  check(guideReview.result==='PASS' && guideReview.sourceRevision===outputs.PublishedRevision
    && guideReview.provenance==='AWS_RELEASE_PREPARATION' && guideReview.modelId==='amazon.nova-lite-v1:0','REVIEWED_GUIDE_REQUIRED');
  const initial=await control(),started=Date.now();
  const manifest=JSON.parse(await readFile(path.join(root,'tests/fixtures/documents/manifest.json'),'utf8'));
  const file=await fixture(root,manifest.documents.find(d=>d.id==='P01'));
  const report=await runDocumentPerformance(transport,file);
  report.legacy=await runPerformance((method,route,options)=>transport.call(method,route,{
    access:options?.token?{token:options.token}:undefined,body:options?.body,key:options?.key}));
  const final=await control();
  report.bedrockInvocationsDuringMeasurement=Number(final.Item.bedrockInvocations?.N??0)-Number(initial.Item.bedrockInvocations?.N??0);
  let correlation;
  for(let attempt=0;attempt<3;attempt++){
    const logs=await invoke(['logs','filter-log-events','--log-group-name','/aws/lambda/'+outputs.DocumentFunctionName,'--start-time',String(started-10000)]);
    correlation=correlateWorkerLogs(logs.events??[],report.cases);
    if(correlation.complete)break;
    if(attempt<2)await pause(10000);
  }
  report.guidePreparationUsage=guideReview.usage;report.guideContextHash=guideReview.contextHash;
  report.observedGenerationCallsInGlobalCounter=report.bedrockInvocationsDuringMeasurement;
  const tokenEvidence=correlation.cacheHitCount===report.sampleCount && report.bedrockInvocationsDuringMeasurement===0;
  report.tokensDuringBenchmark=tokenEvidence?{inputTokens:0,outputTokens:0,totalTokens:0,reason:'CACHE_HITS_AND_UNCHANGED_GLOBAL_COUNTER'}:null;
  report.worker=correlation;report.coldWarmClassification='OBSERVED_LAMBDA_REPORT';report.cacheClassification='OBSERVED_WORKER_LOG';
  report.measurementResult=report.result;
  report.result=report.result==='PASS' && correlation.complete && tokenEvidence && report.legacy.result==='PASS'?'PASS':'FAIL';
  Object.assign(report,{sourceRevision:outputs.PublishedRevision,provenance:'AWS_PUBLIC_API_AND_WORKER_LOGS',region:'us-east-2'});
  await writeFile(args[3],JSON.stringify(report,null,2)+'\n');
  console.log(report.result+': muestras='+report.sampleCount+' p95='+report.latency.p95Milliseconds+' ms; frías='+correlation.coldCount+' calientes='+correlation.warmCount);
  if(report.result!=='PASS')process.exitCode=1;
}
if(process.argv[1] && import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)main().catch(()=>{console.error('BLOCKED: medición no confirmada');process.exitCode=1;});
