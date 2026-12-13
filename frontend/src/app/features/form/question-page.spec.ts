import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { beforeEach, expect, it, vi } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { QuestionPage } from './question-page';
import { SessionFacade } from '../../core/session/session-facade';
import { CredentialsStore } from '../../core/session/credentials-store';
import { API_BASE_URL } from '../../core/api/runtime-config';
import { SessionSnapshot } from '../../core/api/api.models';
import { FocusService } from '../../core/accessibility/focus.service';
import { AnnouncementService } from '../../core/accessibility/announcement.service';

const focus = { heading: vi.fn(), selector: vi.fn() };
const announcement = { say: vi.fn() };
beforeEach(() => {
  localStorage.clear(); vi.clearAllMocks();
  TestBed.configureTestingModule({ imports: [QuestionPage], providers: [
    provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
    { provide: API_BASE_URL, useValue: 'http://localhost:8080/api/v1' },
    { provide: ActivatedRoute, useValue: {
      paramMap: of(convertToParamMap({ fieldId: 'nombreCompleto' })),
      snapshot: { queryParamMap: convertToParamMap({}) },
    } },
    { provide: FocusService, useValue: focus },
    { provide: AnnouncementService, useValue: announcement },
  ] });
  TestBed.inject(CredentialsStore).save({ sessionId: initial.sessionId, token: 'A'.repeat(43), expiresAt: initial.expiresAt });
  TestBed.inject(SessionFacade).accept(initial as SessionSnapshot);
});

it('associates a server field error with the control and preserves the draft until corrected', async () => {
  const fixture = TestBed.createComponent(QuestionPage); fixture.detectChanges();
  const page = fixture.componentInstance, http = TestBed.inject(HttpTestingController);
  const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  page.control.setValue('Ana Demo');
  const save = page.save();
  http.expectOne(r => r.method === 'PATCH').flush({
    status: 422, code: 'VALIDATION_ERROR', detail: 'Revisa la respuesta indicada.', retryable: false,
    errors: [{ fieldId: 'nombreCompleto', pointer: '/value', code: 'INVALID_CHARACTERS', message: 'Corrige el nombre indicado por el servidor.' }],
  }, { status: 422, statusText: 'Unprocessable Content' });
  await save; await fixture.whenStable();
  const input: HTMLInputElement = fixture.nativeElement.querySelector('#answer-text');
  expect(fixture.nativeElement.querySelector('#answer-validation').textContent).toBe('Corrige el nombre indicado por el servidor.');
  expect(input.getAttribute('aria-invalid')).toBe('true');
  expect(input.getAttribute('aria-describedby')).toContain('answer-validation');
  expect(fixture.nativeElement.textContent.split('Corrige el nombre indicado por el servidor.')).toHaveLength(2);
  expect(focus.selector).toHaveBeenCalledExactlyOnceWith('#answer-text');
  expect(announcement.say).not.toHaveBeenCalled(); // Focus announces the associated description once.
  expect(page.session.drafts().nombreCompleto).toBe('Ana Demo');
  expect(page.session.snapshot()!.answers.nombreCompleto).toBeNull();
  expect(navigate).not.toHaveBeenCalled();
  page.control.setValue('Ana Corregida Demo');
  expect(page.validationMessage()).toBe('');
  const retry = page.save();
  http.expectOne(r => r.method === 'PATCH').flush({ ...initial, revision: 1,
    answers: { ...initial.answers, nombreCompleto: { fieldId: 'nombreCompleto', value: 'Ana Corregida Demo', displayValue: 'Ana Corregida Demo', confirmed: true, revision: 1, updatedAt: initial.updatedAt } },
  });
  await retry;
  expect(page.session.drafts().nombreCompleto).toBeUndefined();
  expect(navigate).toHaveBeenCalledWith('/responder/domicilio');
  http.verify();
});

it('keeps an error without a matching field in the operation summary', async () => {
  const fixture = TestBed.createComponent(QuestionPage); fixture.detectChanges();
  const page = fixture.componentInstance, http = TestBed.inject(HttpTestingController);
  page.control.setValue('Ana Demo');
  const save = page.save();
  http.expectOne(r => r.method === 'PATCH').flush({ status: 422, code: 'VALIDATION_FAILED', detail: 'Revisa la solicitud.', retryable: false,
    errors: [{ fieldId: null, pointer: '/confirmed', code: 'REQUIRED_CONFIRMATION', message: 'Confirma la respuesta.' }],
  }, { status: 422, statusText: 'Unprocessable Content' });
  await save; await fixture.whenStable();
  expect(page.validationMessage()).toBe('');
  expect(focus.selector).toHaveBeenCalledExactlyOnceWith('#operation-error');
  expect(fixture.nativeElement.textContent).toContain('Revisa la solicitud.');
  expect(fixture.nativeElement.textContent).toContain('Confirma la respuesta.');
  http.verify();
});
