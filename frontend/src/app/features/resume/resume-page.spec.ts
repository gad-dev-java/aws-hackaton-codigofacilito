import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting,HttpTestingController } from '@angular/common/http/testing';
import { beforeEach,it,expect } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { ResumePage } from './resume-page';
import { CredentialsStore } from '../../core/session/credentials-store';
import { API_BASE_URL } from '../../core/api/runtime-config';
beforeEach(()=>{
  localStorage.clear();
  TestBed.configureTestingModule({imports:[ResumePage],providers:[provideRouter([]),provideHttpClient(),
    provideHttpClientTesting(),{provide:API_BASE_URL,useValue:'http://localhost:8080/api/v1'}]});
});
it('shows confirmed progress and an explicit continue action after GET',async()=>{
  TestBed.inject(CredentialsStore).save({sessionId:initial.sessionId,token:'A'.repeat(43),expiresAt:initial.expiresAt});
  const fixture=TestBed.createComponent(ResumePage);fixture.detectChanges();
  TestBed.inject(HttpTestingController).expectOne(r=>r.method==='GET').flush(initial);
  await fixture.whenStable();
  expect(fixture.nativeElement.textContent).toContain('0 de 6');
  expect(fixture.nativeElement.textContent).toContain('Continuar donde lo dejé');
});
