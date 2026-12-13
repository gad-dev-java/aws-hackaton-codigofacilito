import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { expect, it, vi } from 'vitest';
import completed from '../../../../../contracts/examples/session-completed.json';
import { ReviewPage } from './review-page';
import { API_BASE_URL } from '../../core/api/runtime-config';
import { SessionFacade } from '../../core/session/session-facade';
import { CredentialsStore } from '../../core/session/credentials-store';
import { SessionSnapshot } from '../../core/api/api.models';
import { FocusService } from '../../core/accessibility/focus.service';

it('offers a labelled edit link for a field rejected by export validation', async () => {
  localStorage.clear();
  TestBed.configureTestingModule({ imports: [ReviewPage], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
    { provide: API_BASE_URL, useValue: 'http://localhost:8080/api/v1' },
    { provide: FocusService, useValue: { heading: vi.fn(), selector: vi.fn() } },
  ] });
  TestBed.inject(CredentialsStore).save({ sessionId: completed.sessionId, token: 'A'.repeat(43), expiresAt: completed.expiresAt });
  TestBed.inject(SessionFacade).accept(completed as SessionSnapshot);
  const fixture = TestBed.createComponent(ReviewPage); fixture.detectChanges();
  fixture.componentInstance.reviewed.set(true);
  const finish = fixture.componentInstance.finish();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne(r => r.method === 'POST').flush({ code: 'VALIDATION_ERROR', detail: 'Revisa las respuestas indicadas.', retryable: false,
    errors: [{ fieldId: 'distrito', pointer: '/answers/distrito', code: 'INVALID_OPTION', message: 'Elige Norte, Centro o Sur.' }],
  }, { status: 422, statusText: 'Unprocessable Content' });
  await finish; await fixture.whenStable();
  const link: HTMLAnchorElement = fixture.nativeElement.querySelector('#operation-field-errors a');
  expect(link.textContent).toContain('Corregir Distrito de prueba: Elige Norte, Centro o Sur.');
  expect(link.getAttribute('href')).toBe('/responder/distrito?volver=revision');
  expect(fixture.nativeElement.querySelector('#operation-error').getAttribute('aria-describedby')).toContain('operation-field-errors');
  expect(TestBed.inject(SessionFacade).snapshot()?.answers).toEqual(completed.answers);
  http.verify();
});
