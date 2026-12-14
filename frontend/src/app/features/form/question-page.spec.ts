import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { By } from '@angular/platform-browser';
import { beforeEach, expect, it, vi } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { QuestionPage } from './question-page';
import { SessionFacade } from '../../core/session/session-facade';
import { CredentialsStore } from '../../core/session/credentials-store';
import { API_BASE_URL } from '../../core/api/runtime-config';
import { SessionSnapshot } from '../../core/api/api.models';
import { FocusService } from '../../core/accessibility/focus.service';
import { AnnouncementService } from '../../core/accessibility/announcement.service';
import { OperationStatus } from '../../shared/operation-status';

const focus = { heading: vi.fn(), selector: vi.fn() };
const announcement = { say: vi.fn() };
let params: BehaviorSubject<ReturnType<typeof convertToParamMap>>;
beforeEach(() => {
  localStorage.clear(); vi.clearAllMocks();
  params = new BehaviorSubject(convertToParamMap({ fieldId: 'nombreCompleto' }));
  TestBed.configureTestingModule({ imports: [QuestionPage], providers: [
    provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
    { provide: API_BASE_URL, useValue: 'http://localhost:8080/api/v1' },
    { provide: ActivatedRoute, useValue: {
      paramMap: params,
      snapshot: { queryParamMap: convertToParamMap({}) },
    } },
    { provide: FocusService, useValue: focus },
    { provide: AnnouncementService, useValue: announcement },
  ] });
  TestBed.inject(CredentialsStore).save({ sessionId: initial.sessionId, token: 'A'.repeat(43), expiresAt: initial.expiresAt });
  TestBed.inject(SessionFacade).accept(initial as SessionSnapshot);
});

it.each([
  { field: 'nombreCompleto', previous: 'Nombre Confirmado Demo', draft: 'Ana Demo', corrected: 'Ana Corregida Demo', status: 0 },
  { field: 'nombreCompleto', previous: 'Nombre Confirmado Demo', draft: 'Ana Demo', corrected: 'Ana Corregida Demo', status: 503 },
  { field: 'distrito', previous: 'norte', draft: 'centro', corrected: 'sur', status: 0 },
  { field: 'distrito', previous: 'norte', draft: 'centro', corrected: 'sur', status: 503 },
] as const)('associates a retried $status → 422 with $field and permits a corrected save', async scenario => {
  params.next(convertToParamMap({ fieldId: scenario.field }));
  const session = TestBed.inject(SessionFacade), http = TestBed.inject(HttpTestingController);
  const definition = initial.form.fields.find(field => field.id === scenario.field)!;
  const previous = { fieldId: scenario.field, value: scenario.previous,
    displayValue: definition.options.find(option => option.value === scenario.previous)?.label ?? scenario.previous,
    confirmed: true, revision: 1, updatedAt: initial.updatedAt } as const;
  session.accept({ ...initial, revision: 1, answers: { ...initial.answers, [scenario.field]: previous } } as SessionSnapshot);
  const fixture = TestBed.createComponent(QuestionPage); fixture.detectChanges();
  const page = fixture.componentInstance;
  const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  page.control.setValue(scenario.draft);
  const first = page.save();
  const request = http.expectOne(request => request.method === 'PATCH');
  const key = request.request.headers.get('Idempotency-Key'), body = request.request.body;
  if (scenario.status === 0) request.error(new ProgressEvent('error'));
  else request.flush({ code: 'DEPENDENCY_UNAVAILABLE', detail: 'Intenta confirmar otra vez.', retryable: true },
    { status: 503, statusText: 'Service Unavailable' });
  await first; fixture.detectChanges();
  expect(session.pending()).not.toBeNull();
  focus.selector.mockClear(); announcement.say.mockClear();
  const operation: OperationStatus = fixture.debugElement.query(By.directive(OperationStatus)).componentInstance;
  const retry = operation.retry();
  const repeated = http.expectOne(request => request.method === 'PATCH');
  expect(repeated.request.headers.get('Idempotency-Key')).toBe(key);
  expect(repeated.request.body).toEqual(body);
  const message = 'Corrige esta respuesta indicada por el servidor.';
  repeated.flush({ code: 'VALIDATION_ERROR', detail: 'Revisa la respuesta indicada.', retryable: false,
    errors: [{ fieldId: scenario.field, pointer: '/value', code: 'INVALID_VALUE', message }],
  }, { status: 422, statusText: 'Unprocessable Content' });
  await retry; await fixture.whenStable(); fixture.detectChanges();
  const selector = definition.kind === 'TEXT' ? '#answer-text' : 'input[type=radio]';
  const input: HTMLInputElement = fixture.nativeElement.querySelector(selector);
  expect(page.validationMessage()).toBe(message);
  expect(page.control.errors).toEqual({ server: message });
  expect(input.getAttribute('aria-invalid')).toBe('true');
  expect((definition.kind === 'TEXT' ? input : input.closest('fieldset')!).getAttribute('aria-describedby')).toContain('answer-validation');
  expect(fixture.nativeElement.textContent.split(message)).toHaveLength(2);
  expect(focus.selector).toHaveBeenCalledExactlyOnceWith(selector);
  expect(announcement.say).not.toHaveBeenCalled();
  expect(session.drafts()[scenario.field]).toBe(scenario.draft);
  expect(session.snapshot()!.answers[scenario.field]).toEqual(previous);
  expect(session.pending()).toBeNull(); expect(navigate).not.toHaveBeenCalled();
  page.control.setValue(scenario.corrected);
  const corrected = page.save();
  const accepted = http.expectOne(request => request.method === 'PATCH');
  expect(accepted.request.headers.get('Idempotency-Key')).not.toBe(key);
  expect(accepted.request.body.expectedRevision).toBe(1);
  accepted.flush({ ...initial, revision: 2, answers: { ...initial.answers, [scenario.field]: {
    ...previous, value: scenario.corrected,
    displayValue: definition.options.find(option => option.value === scenario.corrected)?.label ?? scenario.corrected,
    revision: 2,
  } } });
  await corrected;
  expect(session.drafts()[scenario.field]).toBeUndefined();
  expect(navigate).toHaveBeenCalledWith(scenario.field === 'nombreCompleto' ? '/responder/domicilio' : '/responder/taller');
  http.verify();
});

it('focuses the summary when an uncertain save retries with an error without a field', async () => {
  const fixture = TestBed.createComponent(QuestionPage); fixture.detectChanges();
  const page = fixture.componentInstance, http = TestBed.inject(HttpTestingController);
  page.control.setValue('Ana Demo');
  const first = page.save();
  http.expectOne(request => request.method === 'PATCH').error(new ProgressEvent('error'));
  await first; fixture.detectChanges(); focus.selector.mockClear();
  const operation: OperationStatus = fixture.debugElement.query(By.directive(OperationStatus)).componentInstance;
  const retry = operation.retry();
  http.expectOne(request => request.method === 'PATCH').flush({ code: 'VALIDATION_FAILED', detail: 'Revisa la solicitud.', retryable: false,
    errors: [{ fieldId: null, pointer: '/confirmed', code: 'REQUIRED_CONFIRMATION', message: 'Confirma la respuesta.' }],
  }, { status: 422, statusText: 'Unprocessable Content' });
  await retry; await fixture.whenStable();
  expect(page.validationMessage()).toBe('');
  expect(focus.selector).toHaveBeenCalledExactlyOnceWith('#operation-error');
  expect(fixture.nativeElement.textContent).toContain('Confirma la respuesta.');
  http.verify();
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

it('shows current captured source as escaped text and hides it when preparation replaces the guide',()=>{
  const session=TestBed.inject(SessionFacade),documentId='22222222-2222-4222-8222-222222222222';
  const snapshot={...initial,updatedAt:new Date(Date.parse(initial.updatedAt)+1).toISOString(),
    source:{mode:'UPLOAD',document:{documentId,status:'READY',fileName:'captura-demo.pdf',contentType:'application/pdf',fileSizeBytes:100,
      pageCount:1,createdAt:initial.createdAt,updatedAt:initial.updatedAt,problem:null}},
    guide:{...initial.guide,origin:'GENERATED',documentId,items:initial.guide.items.map(item=>({...item,explanation:'Texto seguro <script>contenido</script>',
      source:{...item.source,documentId}}))}} as SessionSnapshot;
  session.accept(snapshot);const fixture=TestBed.createComponent(QuestionPage);fixture.detectChanges();
  expect(fixture.nativeElement.querySelector('#answer-help').textContent).toContain('<script>contenido</script>');
  expect(fixture.nativeElement.querySelector('script')).toBeNull();
  expect(fixture.nativeElement.querySelector('details [data-document-id]').getAttribute('data-document-id')).toBe(documentId);
  expect(fixture.nativeElement.querySelector('details').textContent).toContain('captura-demo.pdf');
  session.accept({...snapshot,updatedAt:new Date(Date.parse(initial.updatedAt)+2).toISOString(),status:'PREPARING',
    guide:{status:'WAITING',origin:null,documentId,items:[]},progress:{...snapshot.progress,currentStep:'PREPARATION',currentFieldId:null,canExport:false}});
  fixture.detectChanges();
  expect(fixture.nativeElement.querySelector('#answer-help')).toBeNull();
  expect(fixture.nativeElement.textContent).toContain('La guía todavía no está disponible');
  expect(fixture.nativeElement.textContent).not.toContain('<script>contenido</script>');
});
