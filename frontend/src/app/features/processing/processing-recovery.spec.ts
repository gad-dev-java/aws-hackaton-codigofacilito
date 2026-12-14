import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, expect, it } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { SessionSnapshot } from '../../core/api/api.models';
import { SessionFacade } from '../../core/session/session-facade';
import { CredentialsStore } from '../../core/session/credentials-store';
import { API_BASE_URL } from '../../core/api/runtime-config';
import { ProcessingPage } from './processing-page';
beforeEach(()=>{localStorage.clear();TestBed.configureTestingModule({imports:[ProcessingPage],providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),
  {provide:API_BASE_URL,useValue:'http://localhost:8080/api/v1'}]});});
function setup(retryable:boolean){
  const facade=TestBed.inject(SessionFacade);
  TestBed.inject(CredentialsStore).save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  const id='22222222-2222-4222-8222-222222222222';
  facade.accept({...initial,status:'PREPARING',source:{mode:'UPLOAD',document:{documentId:id,status:retryable?'FAILED':'REJECTED',
    fileName:'demo.pdf',contentType:'application/pdf',fileSizeBytes:100,pageCount:null,createdAt:initial.createdAt,updatedAt:initial.updatedAt,
    problem:{code:retryable?'ANALYSIS_FAILED':'UNREADABLE_DOCUMENT',message:'Prueba de recuperación.',retryable,
      actions:retryable?['RETRY_ANALYSIS','CHOOSE_FILE','USE_EXAMPLE']:['CHOOSE_FILE','USE_EXAMPLE']}}},
    guide:{status:'FAILED',origin:null,documentId:id,items:[]},
    progress:{...initial.progress,currentStep:'PREPARATION',currentFieldId:null,canExport:false}} as SessionSnapshot);
  const fixture=TestBed.createComponent(ProcessingPage);fixture.detectChanges();return {facade,fixture};
}
it.each([false,true])('shows retry only for a retryable failed document (%s)',retryable=>{
  const {fixture}=setup(retryable);
  const buttons=Array.from(fixture.nativeElement.querySelectorAll('button')) as HTMLButtonElement[];
  expect(buttons.filter(b=>b.textContent?.includes('Reintentar análisis'))).toHaveLength(retryable?1:0);
  expect(buttons.some(b=>b.textContent?.includes('Usar el ejemplo'))).toBe(true);
  TestBed.inject(HttpTestingController).expectNone(r=>r.method==='GET');fixture.destroy();
});
it('never offers questions for a READY status with incomplete or mismatched guide',()=>{
  const {facade,fixture}=setup(true),snapshot=facade.snapshot()!;
  facade.accept({...snapshot,updatedAt:'2099-01-01T00:00:00Z',source:{...snapshot.source,document:{...snapshot.source.document!,status:'READY'}},
    guide:{status:'READY',origin:'GENERATED',documentId:'33333333-3333-4333-8333-333333333333',items:[]}});
  fixture.detectChanges();expect(fixture.nativeElement.textContent).not.toContain('Empezar a responder');
  expect(fixture.nativeElement.textContent).not.toContain('Tu formulario está listo');fixture.destroy();
});
