import {readFile} from 'node:fs/promises';
import {createHash,randomUUID} from 'node:crypto';
import path from 'node:path';
export function check(value,label){if(!value)throw new Error(label);}
export const sha=bytes=>createHash('sha256').update(bytes).digest('hex');
export const pause=ms=>new Promise(resolve=>setTimeout(resolve,ms));
export function statistics(values,goal){
  const sorted=[...values].sort((a,b)=>a-b);
  return {count:values.length,samplesMilliseconds:values,p95Milliseconds:sorted.length?sorted[Math.ceil(sorted.length*.95)-1]:null,
    goalMilliseconds:goal,goalMet:values.length>=20 && sorted[Math.ceil(sorted.length*.95)-1]<=goal};
}
export function validateOutputs(outputs){
  const api=new URL(outputs.ApiBaseUrl),upload=new URL(outputs.UploadPostUrl);
  check(api.protocol==='https:' && /^[a-z0-9]+\.execute-api\.us-east-2\.amazonaws\.com$/.test(api.hostname)
    && api.pathname==='/api/v1' && !api.search && !api.hash && !api.username && !api.password,'API_REGION_OR_ORIGIN');
  check(upload.href==='https://'+outputs.PrivateBucketName+'.s3.us-east-2.amazonaws.com/' && !upload.username,'UPLOAD_ORIGIN');
  check(/^[a-f0-9]{40}$/.test(outputs.PublishedRevision),'MISSING_RELEASE_REVISION');return outputs;
}
export function makeTransport(outputs,fetcher=fetch){
  validateOutputs(outputs);let previous=0;
  async function call(method,route,{access,body,key}={}){
    check(route==='/actuator/health' || /^\/sessions(?:\/[a-f0-9-]{36}(?:\/(?:upload|example|analysis\/retry|export|answers\/[A-Za-z]+|exports\/[a-f0-9-]{36}\/content))?)?$/.test(route),'UNSAFE_API_PATH');
    await pause(Math.max(0,350-(performance.now()-previous)));
    const headers={};if(access)headers.Authorization='Bearer '+access.token;
    if(body!==undefined)headers['Content-Type']='application/json';if(key)headers['Idempotency-Key']=key;
    const start=performance.now();previous=start;
    const response=await fetcher((route==='/actuator/health'?outputs.ApiBaseUrl.replace(/\/api\/v1$/,''):outputs.ApiBaseUrl)+route,{method,headers,body:body===undefined?undefined:JSON.stringify(body),
      redirect:'error',credentials:'omit',signal:AbortSignal.timeout(28000)});
    const bytes=new Uint8Array(await response.arrayBuffer()),type=response.headers.get('content-type')??'';
    return {status:response.status,body:type.includes('json') && bytes.length?JSON.parse(Buffer.from(bytes).toString('utf8')):null,
      bytes,headers:response.headers,replayed:response.headers.get('Idempotency-Replayed')==='true',milliseconds:performance.now()-start};
  }
  async function upload(grant,file,{fields,bytes,mediaType,allowExpired=false}={}){
    check(grant.upload.url===outputs.UploadPostUrl && grant.upload.method==='POST','SIGNED_UPLOAD_ORIGIN');
    check(grant.upload.fileSizeBytes===file.bytes.length && file.bytes.length<=5242880 && (allowExpired || Date.parse(grant.upload.expiresAt)>Date.now()),'SIGNED_UPLOAD_BOUNDS');
    const form=new FormData();for(const [key,value] of Object.entries(fields??grant.upload.fields))form.append(key,value);
    form.append('file',new Blob([bytes??file.bytes],{type:mediaType??file.contentType}),file.fileName);
    const response=await fetcher(grant.upload.url,{method:'POST',body:form,credentials:'omit',redirect:'error',signal:AbortSignal.timeout(65000)});
    return {status:response.status,acceptedAt:performance.now()};
  }
  return {call,upload};
}
export async function fixture(root,entry){
  const file=path.resolve(root,entry.path);check(file.startsWith(path.resolve(root)+path.sep),'FIXTURE_PATH');
  const bytes=await readFile(file);check(sha(bytes)===entry.sha256,'FIXTURE_CHECKSUM');
  const extension=path.extname(file).toLowerCase();
  return {...entry,fileName:path.basename(file),bytes,contentType:extension==='.pdf'?'application/pdf':extension==='.png'?'image/png':
    ['.jpg','.jpeg'].includes(extension)?'image/jpeg':'application/zip'};
}
export async function verifyToolProvenance(root,outputs){
  const manifest=JSON.parse(await readFile(path.join(root,'verification-tools-manifest.json'),'utf8'));
  check(manifest.format==='pasoclaro-verification-v1' && manifest.sourceRevision===outputs.PublishedRevision,'APPROVED_TOOLS_REVISION');
  for(const [name,digest] of Object.entries(manifest.files)){
    const file=path.resolve(root,name);check(file.startsWith(path.resolve(root)+path.sep),'APPROVED_TOOLS_PATH');
    check(sha(await readFile(file))===digest,'APPROVED_TOOL_CHANGED');
  }
  return manifest;
}
export async function create(transport,mode='UPLOAD'){
  const result=await transport.call('POST','/sessions',{body:{templateId:'taller-demo',templateVersion:'v1',inputMode:mode}});
  check(result.status===201,'CREATE_HTTP_'+result.status);
  return {id:result.body.session.sessionId,token:result.body.accessToken,snapshot:result.body.session};
}
export async function authorize(transport,access,file,expectedDocumentId=null,key=randomUUID()){
  return transport.call('POST','/sessions/'+access.id+'/upload',{access,key,
    body:{fileName:file.fileName,contentType:file.contentType,fileSizeBytes:file.bytes.length,expectedDocumentId}});
}
export async function waitDocument(transport,access,{wait=pause,now=performance.now.bind(performance),maximum=310000}={}){
  const end=now()+maximum,stages=[];
  while(now()<end){
    const result=await transport.call('GET','/sessions/'+access.id,{access});
    if([429,503].includes(result.status) && result.body?.retryable){
      const after=Number(result.headers?.get?.('retry-after')??2);
      await wait(Math.max(2000,Number.isFinite(after)?after*1000:2000));continue;
    }
    check(result.status===200,'POLL_HTTP_'+result.status);const doc=result.body.source.document;
    check(doc,'MISSING_CURRENT_DOCUMENT');
    if(stages.at(-1)!==doc.status)stages.push(doc.status);
    if(['READY','REJECTED','FAILED'].includes(doc.status))return {snapshot:result.body,stages,observedAt:now()};
    await wait(Math.max(1000,(result.body.pollAfterSeconds??2)*1000));
  }
  throw new Error('DOCUMENT_DEADLINE_NOT_OBSERVED');
}
export async function writtenJourney(transport,access,snapshot){
  let current=snapshot;
  for(const [field,value] of [['nombreCompleto','Ana Prueba Demo'],['domicilio','Calle Ejemplo s/n'],['distrito','centro'],['taller','manualidades'],['turno','manana'],['apoyoPreferido',null]]){
    const result=await transport.call('PATCH','/sessions/'+access.id+'/answers/'+field,{access,key:randomUUID(),body:{value,confirmed:true,expectedRevision:current.revision}});
    check(result.status===200 && result.body.answers[field]?.value===value,'CONFIRMED_ANSWER');current=result.body;
  }
  let generated=await transport.call('POST','/sessions/'+access.id+'/export',{access,key:randomUUID(),body:{expectedRevision:current.revision,reviewConfirmed:true}});
  check(generated.status===200,'EXPORT_HTTP');
  const first=await transport.call('GET',generated.body.downloadPath,{access});
  check(first.status===200 && Buffer.from(first.bytes).subarray(0,5).toString()==='%PDF-','PDF_CONTENT');
  const previousPath=generated.body.downloadPath;
  const edited=await transport.call('PATCH','/sessions/'+access.id+'/answers/turno',{access,key:randomUUID(),
    body:{value:'tarde',confirmed:true,expectedRevision:current.revision}});
  check(edited.status===200 && edited.body.revision===current.revision+1,'EDIT_CONFIRMED');
  current=edited.body;check((await transport.call('GET',previousPath,{access})).status===409,'OLD_PDF_OUTDATED');
  generated=await transport.call('POST','/sessions/'+access.id+'/export',{access,key:randomUUID(),body:{expectedRevision:current.revision,reviewConfirmed:true}});
  check(generated.status===200,'EDITED_EXPORT_HTTP');
  const pdf=await transport.call('GET',generated.body.downloadPath,{access});
  check(pdf.status===200 && Buffer.from(pdf.bytes).subarray(0,5).toString()==='%PDF-','EDITED_PDF_CONTENT');
  return {pdfBytes:pdf.bytes,exportId:generated.body.exportId,revision:current.revision};
}
export async function runCase(transport,file,{journey=false,onReady,verifyPdf,existing,keepSession=false,...timers}={}){
  let access;const report={id:file.id,expected:file.expected,sha256:file.sha256,result:'FAIL'};
  try{
    access=existing??await create(transport);report.sessionId=access.id;
    const grant=await authorize(transport,access,file,access.snapshot.source.document?.documentId??null);
    if(file.expected==='AUTHORIZATION_REJECTED' || file.expected==='REQUEST_REJECTED'){
      check([400,413,415,422].includes(grant.status),'EXPECTED_REQUEST_REJECTION');
      Object.assign(report,{result:'PASS',observed:'REQUEST_REJECTED',code:grant.body?.code});return report;
    }
    // Unsupported media and declared size are rejected before any upload authorization.
    if(grant.status!==201){
      check(file.expected==='REJECTED' && [413,415,422].includes(grant.status),'AUTHORIZE_HTTP_'+grant.status);
      Object.assign(report,{result:'PASS',observed:'REQUEST_REJECTED',code:grant.body?.code});return report;
    }
    report.documentId=grant.body.documentId;
    const posted=await transport.upload(grant.body,file);check(posted.status===204,'S3_POST_HTTP_'+posted.status);
    const ready=await waitDocument(transport,access,timers),doc=ready.snapshot.source.document;
    access.snapshot=ready.snapshot;
    report.stages=ready.stages;report.observed=doc.status;report.code=doc.problem?.code??null;
    report.acceptedToTerminalMilliseconds=ready.observedAt-posted.acceptedAt;
    check(doc.documentId===grant.body.documentId && doc.status===file.expected,'UNEXPECTED_DOCUMENT_RESULT');
    if(file.problemCode)check(doc.problem?.code===file.problemCode,'UNEXPECTED_DOCUMENT_PROBLEM');
    if(doc.status==='READY'){
      check(ready.snapshot.guide.origin==='GENERATED' && ready.snapshot.guide.documentId===doc.documentId
        && ready.snapshot.guide.items.length===6 && ready.snapshot.guide.items.every(i=>i.source.documentId===doc.documentId),'CURRENT_GUIDE_SOURCES');
      check(Object.values(ready.snapshot.answers).every(a=>a===null),'UNTRUSTED_ANSWERS_IMPORTED');
      if(journey){const written=await writtenJourney(transport,access,ready.snapshot);report.writtenRevision=written.revision;report.pdfSha256=sha(written.pdfBytes);if(verifyPdf){await verifyPdf(written.pdfBytes,file.id);report.pdfFieldsVerified=true;}}
      if(onReady)report.retryVerification=await onReady(access,ready.snapshot);
    }
    report.result='PASS';
  }catch(error){
    // Emit a bounded invariant label; service content and credentials never enter the report.
    report.failure=/^[A-Z0-9_]+$/.test(error.message)?error.message:'TRANSPORT_OR_VALIDATION_FAILED';
  }finally{
    if(access && !keepSession){
      try{report.revoked=(await transport.call('DELETE','/sessions/'+access.id,{access})).status===204;}catch{report.revoked=false;}
      if(!report.revoked)report.result='FAIL';
    }
  }
  return report;
}
