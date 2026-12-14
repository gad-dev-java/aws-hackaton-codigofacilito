import { inject, Injectable } from '@angular/core';
import { UploadAuthorized, UploadRequest } from '../api/api.models';
import { UPLOAD_URL } from '../api/runtime-config';

export function describeFile(file: File, expectedDocumentId: string | null): UploadRequest {
  const extension = file.name.split('.').at(-1)?.toLowerCase();
  const types: Record<string, UploadRequest['contentType']> = { pdf: 'application/pdf', jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png' };
  const contentType = extension ? types[extension] : undefined;
  if (!contentType || (file.type && file.type !== contentType) || file.name.includes('/')
    || file.name.includes(String.fromCharCode(92)) || /\p{Cc}/u.test(file.name)
    || Array.from(file.name).length > 120) throw new Error('Elige un archivo JPG, JPEG, PNG o PDF con un nombre de hasta 120 caracteres.');
  if (!file.size) throw new Error('El archivo está vacío. Elige otro archivo.');
  if (file.size > 5242880) throw new Error('El archivo supera los 5 MiB. Elige uno más pequeño.');
  return { fileName: file.name, contentType, fileSizeBytes: file.size, expectedDocumentId };
}

@Injectable({ providedIn: 'root' })
export class DocumentUpload {
  private readonly endpoint = inject(UPLOAD_URL);
  async send(grant: UploadAuthorized, file: File, signal?: AbortSignal): Promise<void> {
    const upload = grant.upload, body = describeFile(file, null);
    const extension = body.contentType === 'application/pdf' ? 'pdf' : body.contentType === 'image/png' ? 'png' : 'jpg';
    const key = 'uploads/' + grant.session.sessionId + '/' + grant.documentId + '/original.' + extension;
    if (!this.endpoint || upload.url !== this.endpoint || upload.method !== 'POST'
      || upload.successStatus !== 204 || upload.fileSizeBytes !== file.size || upload.maxFileSizeBytes !== 5242880
      || upload.fields['key'] !== key || upload.fields['Content-Type'] !== body.contentType
      || Date.parse(upload.expiresAt) <= Date.now() || !Number.isFinite(Date.parse(upload.expiresAt))
      || Object.keys(upload.fields).some(name => /^(acl|success_action_redirect|redirect)$/i.test(name))) {
      throw new Error('La autorización de subida no está disponible o venció. Consulta el avance antes de elegir otra captura.');
    }
    const form = new FormData();
    for (const [name, value] of Object.entries(upload.fields)) {
      if (typeof value !== 'string') throw new Error('No se pudo confirmar la autorización de subida.');
      form.append(name, value);
    }
    form.append('file', file);
    // Raw fetch bypasses API interceptors. The browser supplies the multipart boundary.
    const response = await fetch(upload.url, { method: 'POST', body: form, credentials: 'omit', redirect: 'error',
      signal: signal ? AbortSignal.any([signal, AbortSignal.timeout(65000)]) : AbortSignal.timeout(65000) });
    if (response.status !== 204) throw new Error('No pudimos confirmar la subida. Consulta el avance antes de volver a enviar el archivo.');
  }
}
