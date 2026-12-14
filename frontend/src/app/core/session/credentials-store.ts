import { DestroyRef, inject, Injectable, signal } from '@angular/core';

export interface SessionAccess {
  readonly sessionId: string;
  readonly token: string;
  readonly expiresAt: string;
}
const KEY = 'pasoclaro.access.v1';
@Injectable({ providedIn: 'root' })
export class CredentialsStore {
  private readonly state = signal<SessionAccess | null>(null);
  private readonly storageState = signal(true);
  readonly access = this.state.asReadonly();
  readonly recoveryAvailable = this.storageState.asReadonly();
  constructor() {
    const changed=(event:StorageEvent)=>{if(event.key===KEY || event.key===null)this.refresh();};
    window.addEventListener('storage',changed);
    inject(DestroyRef).onDestroy(()=>window.removeEventListener('storage',changed));
    try {
      const raw = localStorage.getItem(KEY);
      if (!raw) return;
      const value: unknown = JSON.parse(raw);
      if (!this.valid(value)) { localStorage.removeItem(KEY); return; }
      this.state.set(Object.freeze({
        sessionId: value.sessionId, token: value.token, expiresAt: value.expiresAt,
      }));
    } catch { this.storageState.set(false); }
  }
  refresh():void {
    try {
      const raw=localStorage.getItem(KEY);
      if(raw) {
        const value:unknown=JSON.parse(raw);
        if(this.valid(value))this.state.set(Object.freeze({sessionId:value.sessionId,token:value.token,expiresAt:value.expiresAt}));
      }else this.state.set(null);
    } catch {this.storageState.set(false);}
  }
  save(access: SessionAccess): boolean {
    if (!this.valid(access)) throw new Error('Acceso de sesión no válido');
    try {
      const raw=localStorage.getItem(KEY);
      const stored:unknown=raw?JSON.parse(raw):null;
      if(this.valid(stored) && stored.sessionId!==access.sessionId) {
        this.state.set(Object.freeze({sessionId:stored.sessionId,token:stored.token,expiresAt:stored.expiresAt}));
        return false;
      }
    } catch {this.storageState.set(false);}
    const value = Object.freeze({ sessionId: access.sessionId, token: access.token, expiresAt: access.expiresAt });
    this.state.set(value);
    try { localStorage.setItem(KEY, JSON.stringify(value)); this.storageState.set(true); }
    catch { this.storageState.set(false); }
    return true;
  }
  clear(): void {
    const previous=this.state();
    this.state.set(null);
    try {
      const raw=localStorage.getItem(KEY);
      const stored=raw?JSON.parse(raw):null;
      // Another tab may have started a replacement; never erase its new credential.
      if(!stored || !this.valid(stored) || stored.sessionId===previous?.sessionId) localStorage.removeItem(KEY);
    } catch { this.storageState.set(false); }
  }
  private valid(value: unknown): value is SessionAccess {
    if (typeof value !== 'object' || value === null) return false;
    const row = value as Record<string, unknown>;
    return typeof row['sessionId'] === 'string'
      && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(row['sessionId'])
      && typeof row['token'] === 'string' && /^[A-Za-z0-9_-]{43}$/.test(row['token'])
      && typeof row['expiresAt'] === 'string' && Number.isFinite(Date.parse(row['expiresAt']));
  }
}
