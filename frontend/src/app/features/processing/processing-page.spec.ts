import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { expect, it, vi } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { SessionSnapshot } from '../../core/api/api.models';
import { API_BASE_URL } from '../../core/api/runtime-config';
import { SessionFacade } from '../../core/session/session-facade';
import { CredentialsStore } from '../../core/session/credentials-store';
import { AnnouncementService } from '../../core/accessibility/announcement.service';
import { ProcessingPage } from './processing-page';
it('announces a stage once and waits for the person to enter questions after READY',()=>{
  localStorage.clear();
  const say=vi.fn();
  TestBed.configureTestingModule({imports:[ProcessingPage],providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),
    {provide:API_BASE_URL,useValue:'http://localhost:8080/api/v1'},{provide:AnnouncementService,useValue:{say}}]});
  TestBed.inject(CredentialsStore).save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  const facade=TestBed.inject(SessionFacade),doc={documentId:'22222222-2222-4222-8222-222222222222',status:'AWAITING_UPLOAD',fileName:'demo.pdf',contentType:'application/pdf',
    fileSizeBytes:100,pageCount:null,createdAt:initial.createdAt,updatedAt:initial.updatedAt,problem:null};
  const snapshot={...initial,status:'PREPARING',source:{mode:'UPLOAD',document:doc},guide:{status:'WAITING',origin:null,documentId:doc.documentId,items:[]},
    progress:{...initial.progress,currentStep:'PREPARATION',currentFieldId:null,canExport:false},pollAfterSeconds:2} as SessionSnapshot;
  facade.accept(snapshot);
  const fixture=TestBed.createComponent(ProcessingPage);fixture.detectChanges();
  const http=TestBed.inject(HttpTestingController),navigate=vi.spyOn(TestBed.inject(Router),'navigateByUrl');
  const analyzing={...snapshot,updatedAt:new Date(Date.parse(snapshot.updatedAt)+1).toISOString(),source:{...snapshot.source,document:{...snapshot.source.document!,status:'ANALYZING' as const}}};
  http.expectOne(r=>r.method==='GET').flush(analyzing);fixture.detectChanges();
  facade.accept({...analyzing,updatedAt:new Date(Date.parse(snapshot.updatedAt)+2).toISOString()});fixture.detectChanges();
  expect(say.mock.calls.filter(args=>args[0]==='Reconociendo el formulario')).toHaveLength(1);
  facade.accept({...analyzing,updatedAt:new Date(Date.parse(snapshot.updatedAt)+3).toISOString(),
    source:{...analyzing.source,document:{...analyzing.source.document!,status:'READY'}},
    guide:{...snapshot.guide,status:'READY',origin:'GENERATED',items:(initial as SessionSnapshot).guide.items.map(item=>({...item,source:{...item.source,documentId:doc.documentId}}))},progress:{...snapshot.progress,currentStep:'FORM',currentFieldId:'nombreCompleto'}});
  fixture.detectChanges();
  expect(fixture.nativeElement.textContent).toContain('Tu formulario está listo');
  expect(fixture.nativeElement.textContent).toContain('Empezar a responder');
  expect(navigate).not.toHaveBeenCalled();
  fixture.destroy();http.verify({ignoreCancelled:true});
});
