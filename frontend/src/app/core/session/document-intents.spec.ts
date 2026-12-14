import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { beforeEach, expect, it, vi } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { SessionFacade } from './session-facade';
import { CredentialsStore } from './credentials-store';
import { API_BASE_URL } from '../api/runtime-config';
import { SessionSnapshot, UploadAuthorized } from '../api/api.models';
import { DocumentUpload } from '../documents/document-upload';
const transport={send:vi.fn().mockResolvedValue(undefined)};
beforeEach(()=>{
  localStorage.clear();
  transport.send.mockClear();
  TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting(),
    {provide:API_BASE_URL,useValue:'http://localhost:8080/api/v1'},{provide:DocumentUpload,useValue:transport}]});
});
function setup(){
  const facade=TestBed.inject(SessionFacade),http=TestBed.inject(HttpTestingController);
  TestBed.inject(CredentialsStore).save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  facade.accept(initial as SessionSnapshot);facade.selectFile(new File(['pdf'],'demo.pdf',{type:'application/pdf'}));
  return {facade,http};
}
function grant():UploadAuthorized {
  const documentId='22222222-2222-4222-8222-222222222222';
  const document={documentId,status:'AWAITING_UPLOAD' as const,fileName:'demo.pdf',contentType:'application/pdf' as const,fileSizeBytes:3,
    pageCount:null,createdAt:initial.createdAt,updatedAt:initial.updatedAt,problem:null};
  const session={...initial,status:'PREPARING',updatedAt:new Date(Date.parse(initial.updatedAt)+1).toISOString(),source:{mode:'UPLOAD',document},
    guide:{status:'WAITING',origin:null,documentId,items:[]},progress:{...initial.progress,currentStep:'PREPARATION',currentFieldId:null,canExport:false},pollAfterSeconds:2} as SessionSnapshot;
  return {documentId,session,upload:{method:'POST',url:'https://uploads.pasoclaro.invalid/',fields:{},expiresAt:new Date(Date.now()+60000).toISOString(),
    fileSizeBytes:3,maxFileSizeBytes:5242880,successStatus:204}};
}
it('keeps one frozen authorization intent and consults GET before explicit upload after replay',async()=>{
  const {facade,http}=setup();
  const pending=facade.authorizeUpload();const first=http.expectOne(r=>r.url.endsWith('/upload'));
  const key=first.request.headers.get('Idempotency-Key'),body=first.request.body;
  expect(Object.isFrozen(body)).toBe(true);first.error(new ProgressEvent('error'));await pending;
  expect(facade.pending()?.kind).toBe('UPLOAD');expect(facade.selectedFile()?.name).toBe('demo.pdf');
  expect(transport.send).not.toHaveBeenCalled();
  const replay=facade.retryPending(),again=http.expectOne(r=>r.url.endsWith('/upload'));
  expect(again.request.headers.get('Idempotency-Key')).toBe(key);expect(again.request.body).toEqual(body);
  const response=grant();again.flush(response,{headers:{'Idempotency-Replayed':'true'}});
  await vi.waitFor(()=>expect(facade.pending()).toBeNull());
  http.expectOne(r=>r.method==='GET').flush(response.session);await replay;
  expect(facade.uploadPhase()).toBe('AUTHORIZED');expect(transport.send).not.toHaveBeenCalled();
  const explicit=facade.sendAuthorized();
  await vi.waitFor(()=>expect(transport.send).toHaveBeenCalledOnce());
  http.expectOne(r=>r.method==='GET').flush(response.session);await explicit;
  expect(facade.uploadPhase()).toBe('RECEIVED');http.verify();
});
it('preserves drafts and does not authorize a replacement until they are resolved',async()=>{
  const {facade,http}=setup();facade.setDraft('nombreCompleto','Ana Demo');
  expect(await facade.authorizeUpload()).toBe(false);
  expect(facade.drafts().nombreCompleto).toBe('Ana Demo');expect(facade.selectedFile()?.name).toBe('demo.pdf');
  http.expectNone(r=>r.url.endsWith('/upload'));http.verify();
});
it('invalidates an earlier GET when a document mutation begins at the same answer revision',async()=>{
  const {facade,http}=setup();const old=facade.load();const reading=http.expectOne(r=>r.method==='GET');
  const upload=facade.authorizeUpload();http.expectOne(r=>r.url.endsWith('/upload')).error(new ProgressEvent('error'));await upload;
  reading.flush({...initial,updatedAt:'2099-01-01T00:00:00Z'});expect(await old).toBe(false);
  expect(facade.snapshot()?.updatedAt).toBe(initial.updatedAt);http.verify();
});

it('uses current completed state after replay instead of treating an old expired grant as another upload',async()=>{
  const {facade,http}=setup();
  const first=facade.authorizeUpload();http.expectOne(r=>r.url.endsWith('/upload')).error(new ProgressEvent('error'));await first;
  const replay=facade.retryPending(),response=grant();
  response.upload.expiresAt=new Date(Date.now()-1).toISOString();
  http.expectOne(r=>r.url.endsWith('/upload')).flush(response,{headers:{'Idempotency-Replayed':'true'}});
  await vi.waitFor(()=>expect(facade.pending()).toBeNull());
  http.expectOne(r=>r.method==='GET').flush({...response.session,source:{...response.session.source,
    document:{...response.session.source.document!,status:'READY'}}});
  await replay;expect(facade.uploadPhase()).toBe('RECEIVED');
  expect(transport.send).not.toHaveBeenCalled();http.verify();
});

function failed():SessionSnapshot {
  const session=grant().session;
  return {...session,source:{...session.source,document:{...session.source.document!,status:'FAILED',
    problem:{code:'ANALYSIS_FAILED',message:'No se pudo analizar.',retryable:true,actions:['RETRY_ANALYSIS','CHOOSE_FILE','USE_EXAMPLE']}}}};
}
it('replays the exact retry intention after an uncertain response, then reads current state',async()=>{
  const {facade,http}=setup();facade.accept(failed());const file=facade.selectedFile();
  const call=facade.retryAnalysis(),request=http.expectOne(r=>r.url.endsWith('/analysis/retry'));
  const key=request.request.headers.get('Idempotency-Key'),body=request.request.body;
  expect(Object.isFrozen(body)).toBe(true);request.error(new ProgressEvent('error'));await call;
  expect(facade.pending()?.kind).toBe('RETRY');expect(facade.selectedFile()).toBe(file);
  const retry=facade.retryPending(),repeated=http.expectOne(r=>r.url.endsWith('/analysis/retry'));
  expect(repeated.request.headers.get('Idempotency-Key')).toBe(key);expect(repeated.request.body).toEqual(body);
  repeated.flush(grant().session,{status:202,statusText:'Accepted',headers:{'Idempotency-Replayed':'true'}});
  await vi.waitFor(()=>http.expectOne(r=>r.method==='GET').flush(grant().session));await retry;
  expect(facade.pending()).toBeNull();expect(transport.send).not.toHaveBeenCalled();http.verify();
});
it('requires explicit choice for example and preserves the chosen file and confirmed answers',async()=>{
  const {facade,http}=setup();facade.accept(failed());const file=facade.selectedFile();
  const call=facade.useExample(),request=http.expectOne(r=>r.url.endsWith('/example'));
  expect(request.request.body).toEqual({expectedDocumentId:failed().source.document!.documentId});
  request.flush({...initial,updatedAt:'2099-01-01T00:00:00Z'});
  await vi.waitFor(()=>http.expectOne(r=>r.method==='GET').flush({...initial,updatedAt:'2099-01-01T00:00:00Z'}));
  expect(await call).toBe(true);expect(facade.selectedFile()).toBe(file);
  expect(facade.guideReady()).toBe(true);http.verify();
});
it('keeps drafts before retry or example without sending a request',async()=>{
  const {facade,http}=setup();facade.accept(failed());facade.setDraft('nombreCompleto','Texto sin confirmar');
  expect(await facade.retryAnalysis()).toBe(false);expect(await facade.useExample()).toBe(false);
  expect(facade.drafts().nombreCompleto).toBe('Texto sin confirmar');http.expectNone(r=>r.method==='POST');http.verify();
});
it('does not keep a definitive document quota as an endlessly retryable pending intent',async()=>{
  const {facade,http}=setup();facade.accept(failed());
  const call=facade.retryAnalysis();http.expectOne(r=>r.url.endsWith('/analysis/retry')).flush(
    {code:'LIMIT_REACHED',detail:'Se agotaron los intentos de la sesión.',retryable:false,limitScope:'SESSION'},
    {status:429,statusText:'Too Many Requests'});
  expect(await call).toBe(false);expect(facade.pending()).toBeNull();
  expect(facade.selectedFile()).not.toBeNull();http.verify();
});

it('ignores a retry response after the credential changed, including at the same session id',async()=>{
  const {facade,http}=setup();facade.accept(failed());
  const call=facade.retryAnalysis(),request=http.expectOne(r=>r.url.endsWith('/analysis/retry'));
  facade.credentials.save({sessionId:initial.sessionId,token:'B'.repeat(43),expiresAt:initial.expiresAt});
  request.flush({...initial,updatedAt:'2099-01-01T00:00:00Z'});expect(await call).toBe(false);
  expect(facade.snapshot()?.source.mode).not.toBe('EXAMPLE');http.expectNone(r=>r.method==='GET');http.verify();
});
it('keeps file and draft after an access change in another tab, blocking mutations until explicit resolution',async()=>{
  const {facade,http}=setup();TestBed.tick();facade.setDraft('nombreCompleto','Cambio sin confirmar');
  const file=facade.selectedFile();
  localStorage.removeItem('pasoclaro.access.v1');
  window.dispatchEvent(new StorageEvent('storage',{key:'pasoclaro.access.v1',newValue:null}));TestBed.tick();
  expect(facade.credentials.access()).toBeNull();expect(facade.accessChanged()).toBe(true);
  expect(facade.selectedFile()).toBe(file);expect(facade.drafts().nombreCompleto).toBe('Cambio sin confirmar');
  expect(await facade.authorizeUpload()).toBe(false);http.expectNone(r=>r.method==='POST');
  facade.acknowledgeAccessChange();expect(facade.drafts()).toEqual({});expect(facade.selectedFile()).toBe(file);http.verify();
});
it('keeps the file and consults current document after a document conflict',async()=>{
  const {facade,http}=setup();facade.accept(failed());const file=facade.selectedFile();
  const call=facade.retryAnalysis();http.expectOne(r=>r.url.endsWith('/analysis/retry')).flush(
    {code:'DOCUMENT_CONFLICT',detail:'Otra captura está activa.',retryable:false},{status:409,statusText:'Conflict'});
  await vi.waitFor(()=>http.expectOne(r=>r.method==='GET').flush(grant().session));
  expect(await call).toBe(false);expect(facade.error()?.code).toBe('DOCUMENT_CONFLICT');
  expect(facade.selectedFile()).toBe(file);expect(facade.pending()).toBeNull();http.verify();
});
it('never posts an expired authorization and keeps the file for an explicit new attempt',async()=>{
  const {facade,http}=setup(),call=facade.authorizeUpload(),response=grant();
  response.upload.expiresAt=new Date(Date.now()-1).toISOString();
  http.expectOne(r=>r.url.endsWith('/upload')).flush(response);
  expect(await call).toBe(false);expect(facade.uploadPhase()).toBe('EXPIRED');
  expect(transport.send).not.toHaveBeenCalled();expect(facade.selectedFile()?.name).toBe('demo.pdf');
  expect(facade.error()?.code).toBe('UPLOAD_AUTHORIZATION_EXPIRED');http.verify();
});

it('clears an obsolete pending intent even when a replacement credential snapshot arrived before its effect',async()=>{
  const {facade,http}=setup();TestBed.tick();facade.accept(failed());
  const pending=facade.retryAnalysis();http.expectOne(r=>r.url.endsWith('/analysis/retry')).error(new ProgressEvent('error'));await pending;
  facade.credentials.save({sessionId:initial.sessionId,token:'B'.repeat(43),expiresAt:initial.expiresAt});
  facade.accept({...initial,updatedAt:'2099-01-01T00:00:00Z'} as SessionSnapshot);TestBed.tick();
  expect(facade.pending()).toBeNull();expect(facade.snapshot()?.source.mode).toBe('EXAMPLE');
  expect(facade.accessChanged()).toBe(true);expect(facade.selectedFile()?.name).toBe('demo.pdf');
  expect(await facade.authorizeUpload()).toBe(false);http.verify();
});
