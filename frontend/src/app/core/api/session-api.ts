import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { API_BASE_URL } from './runtime-config';
import { ExportResource, FieldId, SaveAnswerRequest, SessionCreated, SessionSnapshot, UploadRequest, UploadAuthorized, RetryAnalysisRequest, UseExampleRequest } from './api.models';

@Injectable({ providedIn: 'root' })
export class SessionApi {
  private readonly http = inject(HttpClient);
  readonly base = inject(API_BASE_URL);
  create(inputMode: 'EXAMPLE' | 'UPLOAD' = 'EXAMPLE') {
    return this.http.post<SessionCreated>(this.base + '/sessions',
      { templateId: 'taller-demo', templateVersion: 'v1', inputMode }, { observe: 'response', timeout: 28000 });
  }
  authorizeUpload(sessionId: string, body: UploadRequest, key: string) {
    return this.http.post<UploadAuthorized>(this.path(sessionId) + '/upload', body,
      { observe: 'response', timeout: 28000, headers: { 'Idempotency-Key': key } });
  }
  retryAnalysis(sessionId:string,body:RetryAnalysisRequest,key:string){
    return this.http.post<SessionSnapshot>(this.path(sessionId)+'/analysis/retry',body,
      {observe:'response',timeout:28000,headers:{'Idempotency-Key':key}});
  }
  useExample(sessionId:string,body:UseExampleRequest,key:string){
    return this.http.post<SessionSnapshot>(this.path(sessionId)+'/example',body,
      {observe:'response',timeout:28000,headers:{'Idempotency-Key':key}});
  }
  get(sessionId: string) {
    return this.http.get<SessionSnapshot>(this.path(sessionId), { observe: 'response', timeout: 28000 });
  }
  delete(sessionId: string) {
    return this.http.delete<void>(this.path(sessionId), { observe: 'response', timeout: 28000 });
  }
  save(sessionId: string, fieldId: FieldId, body: SaveAnswerRequest, key: string) {
    return this.http.patch<SessionSnapshot>(this.path(sessionId) + '/answers/' + fieldId, body,
      { observe: 'response', timeout: 28000, headers: { 'Idempotency-Key': key } });
  }
  export(sessionId: string, expectedRevision: number, key: string) {
    return this.http.post<ExportResource>(this.path(sessionId) + '/export',
      { expectedRevision, reviewConfirmed: true },
      { observe: 'response', timeout: 28000, headers: { 'Idempotency-Key': key } });
  }
  download(downloadPath: string) {
    if (!/^\/sessions\/[0-9a-f-]{36}\/exports\/[0-9a-f-]{36}\/content$/i.test(downloadPath)) {
      throw new Error('La ruta de descarga no es válida.');
    }
    return this.http.get(this.base + downloadPath, { observe: 'response', responseType: 'blob', timeout: 28000 });
  }
  private path(sessionId: string) {
    if (!/^[0-9a-f-]{36}$/i.test(sessionId)) throw new Error('La sesión no es válida.');
    return this.base + '/sessions/' + sessionId;
  }
}
