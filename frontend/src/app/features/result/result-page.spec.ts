import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { beforeEach, expect, it, vi } from 'vitest';
import completed from '../../../../../contracts/examples/session-completed.json';
import { ResultPage } from './result-page';
import { SessionFacade } from '../../core/session/session-facade';
import { CredentialsStore } from '../../core/session/credentials-store';
import { SessionSnapshot } from '../../core/api/api.models';
import { API_BASE_URL } from '../../core/api/runtime-config';
import { FocusService } from '../../core/accessibility/focus.service';

beforeEach(() => {
  localStorage.clear();
  TestBed.configureTestingModule({ imports: [ResultPage], providers: [
    provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
    { provide: API_BASE_URL, useValue: 'http://localhost:8080/api/v1' },
    { provide: FocusService, useValue: { heading: vi.fn(), selector: vi.fn() } },
  ] });
  TestBed.inject(CredentialsStore).save({ sessionId: completed.sessionId, token: 'A'.repeat(43), expiresAt: completed.expiresAt });
  TestBed.inject(SessionFacade).accept(completed as SessionSnapshot);
});

const blob = (code: string) => new Blob([JSON.stringify({ code, detail: 'El avance ya no está disponible.', retryable: false })],
  { type: 'application/problem+json' });

it.each([[410, 'SESSION_EXPIRED'], [410, 'SESSION_REVOKED'], [401, 'UNAUTHORIZED'], [404, 'SESSION_NOT_FOUND']] as const)
  ('clears only the affected session and navigates after %i %s', async (status, code) => {
    const fixture = TestBed.createComponent(ResultPage); fixture.detectChanges();
    const facade = TestBed.inject(SessionFacade), http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const download = fixture.componentInstance.download();
    http.expectOne(r => r.responseType === 'blob').flush(blob(code), { status, statusText: 'Rejected' });
    await download; await fixture.whenStable();
    expect(facade.credentials.access()).toBeNull();
    expect(localStorage.getItem('pasoclaro.access.v1')).toBeNull();
    expect(facade.snapshot()).toBeNull();
    expect(navigate).toHaveBeenCalledExactlyOnceWith('/avance-no-disponible');
    http.expectNone(r => r.method === 'POST'); http.verify();
  });

it.each([[0, 'NETWORK_ERROR'], [429, 'RATE_LIMITED'], [503, 'EXPORT_UNAVAILABLE'], [404, 'EXPORT_NOT_FOUND'], [409, 'EXPORT_OUTDATED']] as const)
  ('retains a valid session for %i %s and allows a visible retry', async (status, code) => {
    const fixture = TestBed.createComponent(ResultPage); fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController), facade = TestBed.inject(SessionFacade);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const download = fixture.componentInstance.download();
    const request = http.expectOne(r => r.responseType === 'blob');
    if (status === 0) request.error(new ProgressEvent('error'));
    else request.flush(blob(code), { status, statusText: 'Rejected' });
    await download; await fixture.whenStable();
    expect(facade.credentials.access()?.sessionId).toBe(completed.sessionId);
    expect(facade.snapshot()?.answers).toEqual(completed.answers);
    expect(fixture.componentInstance.message()).not.toBe('');
    expect(fixture.componentInstance.downloading()).toBe(false);
    expect(navigate).not.toHaveBeenCalled();
    http.expectNone(r => r.method === 'POST'); http.verify();
  });

it('does not clear a replacement session when an old download finishes late', async () => {
  const fixture = TestBed.createComponent(ResultPage); fixture.detectChanges();
  const http = TestBed.inject(HttpTestingController), facade = TestBed.inject(SessionFacade);
  const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  const download = fixture.componentInstance.download();
  const request = http.expectOne(r => r.responseType === 'blob');
  facade.credentials.clear(); facade.reset();
  const replacement = { ...completed, sessionId: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa' } as SessionSnapshot;
  facade.credentials.save({ sessionId: replacement.sessionId, token: 'B'.repeat(43), expiresAt: completed.expiresAt });
  facade.accept(replacement);
  request.flush(blob('SESSION_EXPIRED'), { status: 410, statusText: 'Gone' });
  await download;
  expect(facade.credentials.access()?.sessionId).toBe(replacement.sessionId);
  expect(facade.snapshot()?.sessionId).toBe(replacement.sessionId);
  expect(navigate).not.toHaveBeenCalled(); http.verify();
});
