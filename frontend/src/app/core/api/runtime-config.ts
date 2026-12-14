import { InjectionToken } from '@angular/core';

declare global {
  var PASOCLARO_CONFIG: Readonly<{ API_BASE_URL: string; UPLOAD_URL?: string }> | undefined;
}
export const API_BASE_URL = new InjectionToken<string>('API_BASE_URL', {
  providedIn: 'root',
  factory: () => {
    const raw = globalThis.PASOCLARO_CONFIG?.API_BASE_URL ?? 'http://localhost:8080/api/v1';
    const url = new URL(raw);
    const local = ['localhost', '127.0.0.1'].includes(globalThis.location?.hostname ?? 'localhost');
    if (url.username || url.password || url.search || url.hash || url.pathname !== '/api/v1'
      || !['http:', 'https:'].includes(url.protocol)
      || (!local && (url.protocol !== 'https:' || ['localhost', '127.0.0.1'].includes(url.hostname)))) {
      throw new Error('La configuración de la API no es válida.');
    }
    return url.href;
  },
});

export const UPLOAD_URL = new InjectionToken<string | null>('UPLOAD_URL', {
  providedIn: 'root',
  factory: () => {
    const raw = globalThis.PASOCLARO_CONFIG?.UPLOAD_URL;
    if (!raw) return null;
    const url = new URL(raw);
    const local = ['localhost', '127.0.0.1'].includes(globalThis.location?.hostname ?? 'localhost');
    const regional = /^https:\/\/[a-z0-9][a-z0-9.-]+\.s3\.us-east-2\.amazonaws\.com\/$/.test(raw);
    if ((!regional && !(local && raw === 'https://uploads.pasoclaro.invalid/'))
      || url.username || url.password || url.search || url.hash || url.pathname !== '/') {
      throw new Error('La configuración de subida no es válida.');
    }
    return url.href;
  },
});
