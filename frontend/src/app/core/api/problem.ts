import { HttpErrorResponse } from '@angular/common/http';
import { BackendProblem } from './api.models';
import { blobText } from './blob-text';

export async function problemFrom(error: unknown): Promise<BackendProblem> {
  let payload: unknown = error instanceof HttpErrorResponse ? error.error : null;
  const status = error instanceof HttpErrorResponse ? error.status : 0;
  if (payload instanceof Blob) {
    try { payload = JSON.parse(await blobText(payload)); } catch { payload = null; }
  }
  if (typeof payload === 'object' && payload !== null) {
    const value = payload as Partial<BackendProblem>;
    if (typeof value.code === 'string' && /^[A-Z][A-Z0-9_]*$/.test(value.code)
      && typeof value.detail === 'string' && typeof value.retryable === 'boolean') {
      return { ...value, status, code: value.code, detail: value.detail, retryable: value.retryable };
    }
  }
  return {
    status, code: status === 0 ? 'NETWORK_ERROR' : 'REQUEST_FAILED',
    detail: status === 0
      ? 'No pudimos conectar. Tu avance confirmado se conserva. Puedes reintentar.'
      : 'No pudimos completar la operación. Tu avance confirmado se conserva.',
    retryable: status === 0 || status === 429 || status >= 500,
  };
}
