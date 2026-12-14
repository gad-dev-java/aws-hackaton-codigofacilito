import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting,HttpTestingController } from '@angular/common/http/testing';
import { beforeEach,it,expect,vi,afterEach } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { SessionRecovery } from './session-recovery';
import { SessionFacade } from './session-facade';
import { CredentialsStore } from './credentials-store';
import { API_BASE_URL } from '../api/runtime-config';

beforeEach(()=>{
  localStorage.clear();
  TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting(),
    {provide:API_BASE_URL,useValue:'http://localhost:8080/api/v1'}]});
});
afterEach(()=>vi.restoreAllMocks());
it('uses GET as authority, retains access on network failure and never creates automatically',async()=>{
  const credentials=TestBed.inject(CredentialsStore),recovery=TestBed.inject(SessionRecovery);
  const http=TestBed.inject(HttpTestingController);
  credentials.save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  const first=recovery.resume();
  http.expectOne(r=>r.method==='GET').error(new ProgressEvent('error'));
  expect(await first).toBeNull();
  expect(credentials.access()).not.toBeNull();
  const second=recovery.resume();
  http.expectOne(r=>r.method==='GET').flush(initial);
  expect(await second).toBe('/responder/nombreCompleto');
  http.verify();
});
it('clears confirmed terminal access and does not recover drafts',async()=>{
  const credentials=TestBed.inject(CredentialsStore),recovery=TestBed.inject(SessionRecovery),facade=TestBed.inject(SessionFacade);
  const http=TestBed.inject(HttpTestingController);
  credentials.save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  facade.setDraft('nombreCompleto','Draft Demo');
  const result=recovery.resume();
  http.expectOne(r=>r.method==='GET').flush({code:'SESSION_EXPIRED',detail:'El avance venció.',retryable:false},
    {status:410,statusText:'Gone'});
  expect(await result).toBe('/avance-no-disponible');
  expect(credentials.access()).toBeNull();
  expect(facade.drafts()).toEqual({});
  http.verify();
});
it('keeps access in memory and reports unavailable storage',()=>{
  vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new DOMException('Blocked','SecurityError');});
  const store=TestBed.inject(CredentialsStore);
  store.save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  expect(store.access()?.sessionId).toBe(initial.sessionId);
  expect(store.recoveryAvailable()).toBe(false);
  expect(localStorage.length).toBe(0);
});

it.each([false,true])('routes preparation with document=%s without a null question URL',async hasDocument=>{
  const credentials=TestBed.inject(CredentialsStore),recovery=TestBed.inject(SessionRecovery),http=TestBed.inject(HttpTestingController);
  credentials.save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  const result=recovery.resume();
  http.expectOne(r=>r.method==='GET').flush({...initial,status:'PREPARING',source:{mode:'UPLOAD',document:hasDocument?{documentId:'22222222-2222-4222-8222-222222222222'}:null},
    guide:{status:'WAITING',origin:null,documentId:null,items:[]},progress:{...initial.progress,currentStep:'PREPARATION',currentFieldId:null,canExport:false}});
  expect(await result).toBe(hasDocument?'/procesando':'/preparar?modo=captura');http.verify();
});
