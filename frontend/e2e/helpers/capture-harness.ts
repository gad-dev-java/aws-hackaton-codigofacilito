import { expect, Page, Route } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import initial from '../../../contracts/examples/session-initial.json';
import { SessionSnapshot, DocumentStatus, UploadAuthorized } from '../../src/app/core/api/api.models';

const api='https://api.pasoclaro.invalid/api/v1',uploadUrl='https://uploads.pasoclaro.invalid/';
const sessionId='11111111-1111-4111-8111-111111111111',token='A'.repeat(43);
const photo=path.resolve(__dirname,'../../../tests/fixtures/documents/P05-foto-celular.jpg');
export async function harness(page:Page) {
  const start=new Date().toISOString(),expiry=new Date(Date.now()+86400000).toISOString();
  let snapshot=structuredClone({...initial,sessionId,createdAt:start,updatedAt:start,expiresAt:expiry}) as SessionSnapshot;
  let retryFault: null|'NETWORK'|'SERVICE'|'CONFLICT'=null,expireNext=false;
  const retries:{key:string;body:unknown}[]=[];
  const completed=new Map<string,SessionSnapshot>();
  let reads=0,uploads=0,s3Posts=0,tick=Date.now(),hold=false,skipHeld=0;
  let release: null|(()=>Promise<void>)=null;
  const errors:string[]=[];
  page.on('pageerror',error=>errors.push(error.message));
  const cors={'Access-Control-Allow-Origin':'http://localhost:4200','Access-Control-Allow-Methods':'GET,POST,PATCH,DELETE,OPTIONS',
    'Access-Control-Allow-Headers':'Authorization,Content-Type,Idempotency-Key','Access-Control-Expose-Headers':'Idempotency-Replayed,Content-Disposition'};
  function touch(){snapshot.updatedAt=new Date(++tick).toISOString();}
  function pending() {
    snapshot.status='PREPARING';snapshot.guide={status:'WAITING',origin:null,documentId:snapshot.source.document?.documentId??null,items:[]};
    snapshot.progress={...snapshot.progress,currentStep:'PREPARATION',currentFieldId:null,canExport:false};snapshot.pollAfterSeconds=2;
  }
  function progress() {
    const fields=snapshot.form.fields,confirmed=fields.filter(f=>snapshot.answers[f.id]?.confirmed);
    const required=confirmed.filter(f=>f.required).length,missing=fields.find(f=>!snapshot.answers[f.id]?.confirmed);
    const step=snapshot.export?.status==='READY'?'RESULT':missing?'FORM':'REVIEW';
    snapshot.progress={currentStep:step,currentFieldId:step==='FORM'?missing!.id:null,confirmedCount:confirmed.length,
      requiredConfirmedCount:required,totalFields:6,requiredFields:5,canExport:required===5};
    snapshot.status=snapshot.export?.status==='READY'?'COMPLETED':'ACTIVE';
  }
  function stage(status:DocumentStatus){
    if(!snapshot.source.document)throw new Error('No document');
    snapshot.source.document.status=status;touch();
    if(status==='READY'){
      const id=snapshot.source.document.documentId;
      snapshot.guide={status:'READY',origin:'GENERATED',documentId:id,items:initial.guide.items.map(item=>({...item,source:{...item.source,documentId:id}}))};
      snapshot.pollAfterSeconds=null;progress();
    }
  }
  await page.route('**/config.js',route=>route.fulfill({contentType:'application/javascript',
    body:'globalThis.PASOCLARO_CONFIG=Object.freeze('+JSON.stringify({API_BASE_URL:api,UPLOAD_URL:uploadUrl})+');'}));
  await page.route(uploadUrl,async route=>{
    expect(route.request().method()).toBe('POST');expect(route.request().headers()['authorization']).toBeUndefined();
    expect(route.request().headers()['content-type']).toContain('multipart/form-data; boundary=');
    expect(route.request().postDataBuffer()?.toString('latin1')).toContain('name="file"');
    s3Posts++;stage('QUEUED');await route.fulfill({status:204,headers:cors});
  });
  await page.route(api+'/**',async route=>{
    const request=route.request(),pathname=new URL(request.url()).pathname,method=request.method();
    if(method==='OPTIONS'){await route.fulfill({status:204,headers:cors});return;}
    const respond=(body:unknown,status=200)=>route.fulfill({status,contentType:'application/json',headers:cors,body:JSON.stringify(body)});
    if(method==='POST' && pathname==='/api/v1/sessions'){
      expect(request.headers()['authorization']).toBeUndefined();expect(request.postDataJSON().inputMode).toBe('UPLOAD');
      snapshot.source={mode:'UPLOAD',document:null};pending();touch();
      await respond({session:snapshot,accessToken:token,tokenType:'Bearer'},201);return;
    }
    expect(request.headers()['authorization']).toBe('Bearer '+token);
    if(method==='GET' && pathname==='/api/v1/sessions/'+sessionId){
      reads++;
      if(hold && skipHeld--<=0){
        hold=false;const old=structuredClone(snapshot);old.updatedAt='2099-01-01T00:00:00Z';
        release=async()=>{try{await respond(old);}catch{/* Cancelled read cannot restore old state. */}};
        return;
      }
      await respond(snapshot);return;
    }
    if(method==='POST' && pathname.endsWith('/analysis/retry')){
      const body=request.postDataJSON(),key=request.headers()['idempotency-key'];
      retries.push({key,body});
      if(completed.has(key)){
        await route.fulfill({status:202,contentType:'application/json',headers:{...cors,'Idempotency-Replayed':'true'},body:JSON.stringify(completed.get(key))});return;
      }
      expect(body.expectedDocumentId).toBe(snapshot.source.document!.documentId);
      if(retryFault==='SERVICE'){retryFault=null;await respond({code:'DEPENDENCY_UNAVAILABLE',detail:'No pudimos confirmar el análisis. Conservamos tu avance.',retryable:true},503);return;}
      if(retryFault==='CONFLICT'){
        retryFault=null;snapshot.source.document!.documentId='55555555-5555-4555-8555-555555555555';touch();
        await respond({code:'DOCUMENT_CONFLICT',detail:'Otra captura está activa. Conservamos el archivo elegido.',retryable:false},409);return;
      }
      const lost=retryFault==='NETWORK';retryFault=null;
      snapshot.source.document={...snapshot.source.document!,documentId:'66666666-6666-4666-8666-666666666666',status:'QUEUED',problem:null};
      pending();touch();completed.set(key,structuredClone(snapshot));
      if(lost){await route.abort('failed');return;}
      await respond(snapshot,202);return;
    }
    if(method==='POST' && pathname.endsWith('/example')){
      expect(request.postDataJSON().expectedDocumentId).toBe(snapshot.source.document?.documentId??null);
      snapshot.source={mode:'EXAMPLE',document:null};
      snapshot.guide=structuredClone(initial.guide) as SessionSnapshot['guide'];
      progress();touch();snapshot.pollAfterSeconds=null;await respond(snapshot);return;
    }
    if(method==='POST' && pathname.endsWith('/upload')){
      const body=request.postDataJSON(),previous=snapshot.source.document?.documentId??null;
      expect(body.expectedDocumentId).toBe(previous);expect(body.contentType).toBe('image/jpeg');
      uploads++;const id=uploads===1?'22222222-2222-4222-8222-222222222222':'33333333-3333-4333-8333-333333333333';
      snapshot.source={mode:'UPLOAD',document:{documentId:id,status:'AWAITING_UPLOAD',fileName:body.fileName,contentType:body.contentType,
        fileSizeBytes:body.fileSizeBytes,pageCount:null,createdAt:start,updatedAt:start,problem:null}};pending();touch();
      const grant:UploadAuthorized={documentId:id,session:snapshot,upload:{method:'POST',url:uploadUrl,fields:{
        key:'uploads/'+sessionId+'/'+id+'/original.jpg','Content-Type':'image/jpeg',policy:'CONTROLLED_TEST_POLICY'},
        expiresAt:new Date(Date.now()+(expireNext?-1000:60000)).toISOString(),fileSizeBytes:body.fileSizeBytes,maxFileSizeBytes:5242880,successStatus:204}};
      expireNext=false;await respond(grant,201);return;
    }
    if(method==='PATCH' && pathname.includes('/answers/')){
      const id=pathname.split('/').at(-1)! as keyof typeof snapshot.answers,body=request.postDataJSON();
      expect(body.expectedRevision).toBe(snapshot.revision);snapshot.revision++;touch();
      const field=snapshot.form.fields.find(f=>f.id===id)!;
      snapshot.answers[id]={fieldId:id,value:body.value,displayValue:body.value===null?'No indicado':field.options.find(o=>o.value===body.value)?.label??body.value,
        confirmed:true,revision:snapshot.revision,updatedAt:snapshot.updatedAt};
      if(snapshot.export)snapshot.export.status='OUTDATED';progress();await respond(snapshot);return;
    }
    if(method==='POST' && pathname.endsWith('/export')){
      expect(request.postDataJSON().expectedRevision).toBe(snapshot.revision);
      const resource={exportId:'44444444-4444-4444-8444-444444444444',revision:snapshot.revision,
        downloadPath:'/sessions/'+sessionId+'/exports/44444444-4444-4444-8444-444444444444/content',
        mediaType:'application/pdf' as const,fileName:'inscripcion-taller-demo-v1.pdf' as const,createdAt:start,expiresAt:expiry};
      snapshot.export={status:'READY',resource};touch();progress();await respond(resource);return;
    }
    if(method==='GET' && pathname.endsWith('/content')){
      await route.fulfill({status:200,contentType:'application/pdf',headers:{...cors,'Content-Disposition':'attachment; filename="inscripcion-taller-demo-v1.pdf"'},
        body:await readFile(path.resolve(__dirname,'../../../tests/fixtures/documents/P01-original.pdf'))});return;
    }
    throw new Error('Unexpected controlled API operation: '+method+' '+pathname);
  });
  function fail(code:'UNREADABLE_DOCUMENT'|'ANALYSIS_FAILED'='ANALYSIS_FAILED'){
    const retryable=code==='ANALYSIS_FAILED';
    snapshot.source.document!.status=retryable?'FAILED':'REJECTED';
    snapshot.source.document!.problem={code,message:retryable?'No pudimos preparar esta captura.':'La imagen no se lee bien. Toma otra foto de la página completa.',
      retryable,actions:retryable?['RETRY_ANALYSIS','CHOOSE_FILE','USE_EXAMPLE']:['CHOOSE_FILE','USE_EXAMPLE']};
    snapshot.guide={status:'FAILED',origin:null,documentId:snapshot.source.document!.documentId,items:[]};touch();
  }
  return {stage,fail,errors,retries,expireAuthorization(){expireNext=true;},retryFault(value:'NETWORK'|'SERVICE'|'CONFLICT'){retryFault=value;},get reads(){return reads;},get uploads(){return uploads;},get s3Posts(){return s3Posts;},
    holdNextRead(){hold=true;skipHeld=1;},get held(){return release!==null;},async releaseOld(){if(release)await release();},get snapshot(){return snapshot;}};
}
export async function uploadPhoto(page:Page){
  await page.locator('#document-file').setInputFiles(photo);
  await page.getByRole('button',{name:'Analizar formulario',exact:true}).click();
  await expect(page).toHaveURL(/\/procesando$/);
}
