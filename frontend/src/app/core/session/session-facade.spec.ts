import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { beforeEach, it, expect } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { SessionFacade } from './session-facade';
import { CredentialsStore } from './credentials-store';
import { API_BASE_URL } from '../api/runtime-config';
import { SessionSnapshot } from '../api/api.models';

beforeEach(() => {localStorage.clear();TestBed.configureTestingModule({providers:[
  provideHttpClient(),provideHttpClientTesting(),{provide:API_BASE_URL,useValue:'http://localhost:8080/api/v1'},
]});});
it('keeps drafts in memory and one exact intent while a write is uncertain', async () => {
  const facade = TestBed.inject(SessionFacade);
  const http = TestBed.inject(HttpTestingController);
  TestBed.inject(CredentialsStore).save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  facade.accept(initial as SessionSnapshot);
  facade.setDraft('nombreCompleto','Ana Demo');
  expect(facade.snapshot()!.answers.nombreCompleto).toBeNull();
  const pending = facade.save('nombreCompleto');
  const request = http.expectOne(r => r.method === 'PATCH');
  const key = request.request.headers.get('Idempotency-Key');
  const body = request.request.body;
  expect(facade.busy()).toBe(true);
  await expect(facade.save('distrito')).rejects.toThrow();
  request.error(new ProgressEvent('error'));
  await pending;
  expect(facade.pending()).not.toBeNull();
  const retry = facade.retryPending();
  const repeated = http.expectOne(r => r.method === 'PATCH');
  expect(repeated.request.headers.get('Idempotency-Key')).toBe(key);
  expect(repeated.request.body).toEqual(body);
  repeated.flush({...initial,revision:1,answers:{...initial.answers,nombreCompleto:{
    fieldId:'nombreCompleto',value:'Ana Demo',displayValue:'Ana Demo',confirmed:true,revision:1,updatedAt:initial.updatedAt,
  }}});
  await retry;
  expect(facade.pending()).toBeNull();
  expect(facade.snapshot()!.revision).toBe(1);
  facade.accept(initial as SessionSnapshot);
  expect(facade.snapshot()!.revision).toBe(1);
  http.verify();
});
it('ignores a GET started before a new confirmed revision',async()=>{
  const facade=TestBed.inject(SessionFacade),http=TestBed.inject(HttpTestingController);
  TestBed.inject(CredentialsStore).save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  facade.accept(initial as SessionSnapshot);
  const old=facade.load();const get=http.expectOne(r=>r.method==='GET');
  facade.setDraft('nombreCompleto','Ana Demo');
  const save=facade.save('nombreCompleto');
  http.expectOne(r=>r.method==='PATCH').flush({...initial,revision:1});
  await save;get.flush(initial);await old;
  expect(facade.snapshot()!.revision).toBe(1);http.verify();
});
