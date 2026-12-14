import { TestBed } from '@angular/core/testing';
import { HttpClient,provideHttpClient,withInterceptors } from '@angular/common/http';
import { HttpTestingController,provideHttpClientTesting } from '@angular/common/http/testing';
import { it,expect } from 'vitest';
import { sessionAuthInterceptor } from './session-auth.interceptor';
import { API_BASE_URL } from './runtime-config';
import { CredentialsStore } from '../session/credentials-store';

it('sends the token only to the configured origin and exact base segment',()=>{
  localStorage.clear();
  TestBed.configureTestingModule({providers:[provideHttpClient(withInterceptors([sessionAuthInterceptor])),
    provideHttpClientTesting(),{provide:API_BASE_URL,useValue:'https://api.example.test/api/v1'}]});
  const http=TestBed.inject(HttpClient),testing=TestBed.inject(HttpTestingController);
  TestBed.inject(CredentialsStore).save({sessionId:'11111111-1111-4111-8111-111111111111',token:'A'.repeat(43),expiresAt:'2026-12-13T22:00:00Z'});
  for(const [url,expected] of [
    ['https://api.example.test/api/v1/sessions/example',true],
    ['https://api.example.test.evil.test/api/v1/sessions/example',false],
    ['https://api.example.test/api/v10/sessions/example',false],
    ['https://another.test/api/v1/sessions/example',false],
    ['https://fixture.s3.us-east-2.amazonaws.com/',false],
  ] as const) {
    http.get(url).subscribe();
    const request=testing.expectOne(url);
    expect(request.request.headers.has('Authorization')).toBe(expected);
    request.flush({});
  }
  http.post('https://api.example.test/api/v1/sessions',{}).subscribe();
  const creation=testing.expectOne('https://api.example.test/api/v1/sessions');
  expect(creation.request.headers.has('Authorization')).toBe(false);creation.flush({});
  testing.verify();
});
