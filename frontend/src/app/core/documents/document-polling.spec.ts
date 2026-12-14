import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { beforeEach, afterEach, expect, it, vi } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { SessionSnapshot } from '../api/api.models';
import { API_BASE_URL } from '../api/runtime-config';
import { SessionFacade } from '../session/session-facade';
import { CredentialsStore } from '../session/credentials-store';
import { DocumentPolling } from './document-polling';
function pending():SessionSnapshot{
  return {...initial,status:'PREPARING',source:{mode:'UPLOAD',document:{documentId:'22222222-2222-4222-8222-222222222222',status:'AWAITING_UPLOAD',
    fileName:'demo.pdf',contentType:'application/pdf',fileSizeBytes:100,pageCount:null,createdAt:initial.createdAt,updatedAt:initial.updatedAt,problem:null}},
    guide:{status:'WAITING',origin:null,documentId:'22222222-2222-4222-8222-222222222222',items:[]},
    progress:{...initial.progress,currentStep:'PREPARATION',currentFieldId:null,canExport:false},pollAfterSeconds:2} as SessionSnapshot;
}
beforeEach(()=>{
  localStorage.clear();
  vi.useFakeTimers();
  TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting(),DocumentPolling,
    {provide:API_BASE_URL,useValue:'http://localhost:8080/api/v1'}]});
  TestBed.inject(CredentialsStore).save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  TestBed.inject(SessionFacade).accept(pending());
});
afterEach(()=>{TestBed.inject(DocumentPolling).stop();vi.useRealTimers();});
it('keeps one request in flight and waits two seconds from completion',async()=>{
  const polling=TestBed.inject(DocumentPolling),http=TestBed.inject(HttpTestingController);
  polling.start();const first=http.expectOne(r=>r.method==='GET');
  await vi.advanceTimersByTimeAsync(10000);http.expectNone(r=>r.method==='GET');
  first.flush(pending());await vi.advanceTimersByTimeAsync(1999);http.expectNone(r=>r.method==='GET');
  await vi.advanceTimersByTimeAsync(1);const second=http.expectOne(r=>r.method==='GET');
  polling.stop();expect(second.cancelled).toBe(true);http.verify({ignoreCancelled:true});
});
it('cancels an in-flight query after 120 seconds without declaring server failure',async()=>{
  const polling=TestBed.inject(DocumentPolling),http=TestBed.inject(HttpTestingController);
  polling.start();const request=http.expectOne(r=>r.method==='GET');
  await vi.advanceTimersByTimeAsync(120000);
  expect(request.cancelled).toBe(true);expect(polling.timedOut()).toBe(true);
  expect(TestBed.inject(SessionFacade).snapshot()?.source.document?.status).toBe('AWAITING_UPLOAD');
  http.verify({ignoreCancelled:true});
});
it('does not poll a ready document or restart on its snapshot updates',()=>{
  const facade=TestBed.inject(SessionFacade),snapshot=pending();
  snapshot.source.document!.status='READY';snapshot.guide.status='READY';snapshot.guide.origin='GENERATED';
  facade.accept(snapshot);
  TestBed.inject(DocumentPolling).start();TestBed.inject(DocumentPolling).start();
  TestBed.inject(HttpTestingController).expectNone(r=>r.method==='GET');
});
it('cancels old context and ignores an obsolete response when a new intent starts',()=>{
  const polling=TestBed.inject(DocumentPolling),http=TestBed.inject(HttpTestingController);
  polling.start();const first=http.expectOne(r=>r.method==='GET');
  TestBed.inject(SessionFacade).beginLifecycle();polling.start();
  expect(first.cancelled).toBe(true);http.verify({ignoreCancelled:true});
});

it('respects Retry-After and does not restart an automatic polling loop after a rate error',async()=>{
  const polling=TestBed.inject(DocumentPolling),http=TestBed.inject(HttpTestingController);
  polling.start();http.expectOne(r=>r.method==='GET').flush(
    {code:'RATE_LIMITED',detail:'Espera para consultar.',retryable:true,limitScope:'REQUEST_RATE'},
    {status:429,statusText:'Too Many Requests',headers:{'Retry-After':'5'}});
  await vi.advanceTimersByTimeAsync(0);polling.consult();http.expectNone(r=>r.method==='GET');
  await vi.advanceTimersByTimeAsync(5000);http.expectNone(r=>r.method==='GET');
  polling.consult();http.expectOne(r=>r.method==='GET').flush(pending());http.verify();
});
