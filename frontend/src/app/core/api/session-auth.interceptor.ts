import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { CredentialsStore } from '../session/credentials-store';
import { API_BASE_URL } from './runtime-config';

export const sessionAuthInterceptor: HttpInterceptorFn = (request, next) => {
  const base = new URL(inject(API_BASE_URL));
  const target = new URL(request.url, globalThis.location?.origin ?? base.origin);
  const within = target.origin === base.origin
    && (target.pathname === base.pathname || target.pathname.startsWith(base.pathname + '/'));
  if (!within) return next(request);
  if (request.method === 'POST' && target.pathname === base.pathname + '/sessions') {
    return next(request.clone({ headers: request.headers.delete('Authorization') }));
  }
  const access = inject(CredentialsStore).access();
  return next(access ? request.clone({ setHeaders: { Authorization: 'Bearer ' + access.token } }) : request);
};
