import { computed, inject, Injectable, signal } from '@angular/core';
import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { SessionApi } from '../api/session-api';
import { CredentialsStore } from './credentials-store';
import { BackendProblem, ExportResource, FieldId, SaveAnswerRequest, SessionSnapshot } from '../api/api.models';
import { problemFrom } from '../api/problem';
import { validate } from '../../shared/form/form-validator';

type Intent = {key:string;sessionId:string;kind:'SAVE';field:FieldId;body:SaveAnswerRequest}
  | {key:string;sessionId:string;kind:'EXPORT';revision:number};
@Injectable({providedIn:'root'})
export class SessionFacade {
  private readonly api=inject(SessionApi);
  readonly credentials=inject(CredentialsStore);
  private readonly current=signal<SessionSnapshot|null>(null);
  readonly snapshot=this.current.asReadonly();
  private readonly draftsState=signal<Partial<Record<FieldId,string|null>>>({});
  readonly drafts=this.draftsState.asReadonly();
  private readonly pendingState=signal<Intent|null>(null);
  readonly pending=this.pendingState.asReadonly();
  private readonly busyState=signal(false);
  readonly busy=this.busyState.asReadonly();
  private readonly errorState=signal<BackendProblem|null>(null);
  readonly error=this.errorState.asReadonly();
  private readonly retryAtState=signal(0);
  readonly retryAt=this.retryAtState.asReadonly();
  readonly hasDrafts=computed(()=>Object.keys(this.drafts()).length>0);
  private generation=0;
  accept(snapshot:SessionSnapshot):void {
    const access=this.credentials.access();
    if(access && access.sessionId!==snapshot.sessionId) return;
    const before=this.current();
    if(before?.sessionId===snapshot.sessionId && (before.revision>snapshot.revision
      || (before.revision===snapshot.revision && (Date.parse(before.updatedAt)>Date.parse(snapshot.updatedAt)
        || (Date.parse(before.updatedAt)===Date.parse(snapshot.updatedAt) && before.export?.status==='READY' && snapshot.export?.status!=='READY'))))) return;
    this.current.set(snapshot);
  }
  setDraft(field:FieldId,value:string|null):void {
    this.draftsState.update(d=>({...d,[field]:value}));this.errorState.set(null);
  }
  discardDraft(field:FieldId):void {
    this.draftsState.update(d=>{const copy={...d};delete copy[field];return copy;});
  }
  discardAll():void {this.draftsState.set({});}
  value(field:FieldId):string|null {
    return Object.hasOwn(this.drafts(),field)?this.drafts()[field]??null:this.snapshot()?.answers[field]?.value??null;
  }
  async create():Promise<boolean> {
    if(this.busy() || this.pending() || this.credentials.access()) throw new Error('Ya existe un avance. Continúalo o confirma su borrado.');
    this.busyState.set(true);this.errorState.set(null);
    try {
      return navigator.locks?await navigator.locks.request('pasoclaro-create-session',()=>this.createLocked()):await this.createLocked();
    } catch(error) {this.errorState.set(await problemFrom(error));return false;}
    finally {this.busyState.set(false);}
  }
  private async createLocked():Promise<boolean> {
    this.credentials.refresh();
    if(this.credentials.access()) {
      this.errorState.set({status:409,code:'SESSION_EXISTS',detail:'Otra pestaña comenzó un avance. Puedes continuarlo sin reemplazar su acceso.',retryable:false});
      return false;
    }
    try {
      const response=await firstValueFrom(this.api.create());
      const created=response.body!;
      if(!this.credentials.save({sessionId:created.session.sessionId,token:created.accessToken,expiresAt:created.session.expiresAt})) {
        this.errorState.set({status:409,code:'SESSION_EXISTS',detail:'Encontramos otro avance en este navegador. Conservamos su acceso para que puedas retomarlo.',retryable:false});
        return false;
      }
      this.accept(created.session);this.generation++;return true;
    } catch(error) {this.errorState.set(await problemFrom(error));return false;}
  }
  async load():Promise<boolean> {
    const access=this.credentials.access();
    if(!access) return false;
    const generation=this.generation;
    this.errorState.set(null);
    try {
      const response=await firstValueFrom(this.api.get(access.sessionId));
      if(this.credentials.access()?.sessionId!==access.sessionId) return false;
      if(generation===this.generation) this.accept(response.body!);
      return true;
    } catch(error) {
      if(this.credentials.access()?.sessionId!==access.sessionId)return false;
      this.errorState.set(await problemFrom(error));return false;
    }
  }
  async save(field:FieldId):Promise<boolean> {
    if(this.busy() || this.pending()) throw new Error('Resuelve la confirmación pendiente antes de continuar.');
    const snapshot=this.snapshot();
    if(!snapshot) throw new Error('Primero abre un avance.');
    const raw=this.value(field);
    const result=validate(snapshot.form.fields.find(f=>f.id===field)!,raw);
    if(!result.valid) {
      this.errorState.set({status:422,code:'VALIDATION_ERROR',detail:result.message!,retryable:false,
        errors:[{fieldId:field,pointer:'/value',code:result.code!,message:result.message!}]});
      return false;
    }
    this.pendingState.set({kind:'SAVE',key:crypto.randomUUID(),sessionId:snapshot.sessionId,field,
      body:{value:raw,confirmed:true,expectedRevision:snapshot.revision}});
    return this.execute();
  }
  async export():Promise<boolean> {
    if(this.busy() || this.pending() || this.hasDrafts()) throw new Error('Guarda o descarta los cambios antes de generar el PDF.');
    const snapshot=this.snapshot();
    if(!snapshot?.progress.canExport) return false;
    this.pendingState.set({kind:'EXPORT',key:crypto.randomUUID(),sessionId:snapshot.sessionId,revision:snapshot.revision});
    return this.execute();
  }
  retryPending():Promise<boolean> {
    if(this.busy() || Date.now()<this.retryAt()) return Promise.resolve(false);
    return this.execute();
  }
  private async execute():Promise<boolean> {
    const intent=this.pending();if(!intent)return false;
    this.busyState.set(true);this.errorState.set(null);this.generation++;
    try {
      const response= intent.kind==='SAVE'
        ? await firstValueFrom(this.api.save(intent.sessionId,intent.field,intent.body,intent.key))
        : await firstValueFrom(this.api.export(intent.sessionId,intent.revision,intent.key));
      if(intent.kind==='SAVE') {this.accept(response.body as SessionSnapshot);this.discardDraft(intent.field);}
      if(intent.kind==='EXPORT' || response.headers.get('Idempotency-Replayed')==='true') {
        if(!await this.load()) return false;
      }
      this.pendingState.set(null);
      return true;
    } catch(error) {
      const problem=await problemFrom(error);this.errorState.set(problem);
      const uncertain=problem.retryable || problem.status===0 || problem.status>=500;
      if(error instanceof HttpErrorResponse) {
        const wait=Number(error.headers.get('Retry-After'));
        this.retryAtState.set(Date.now()+Math.max(0,Number.isFinite(wait)?wait:0)*1000);
      }
      if(!uncertain) this.pendingState.set(null);
      if(problem.code==='REVISION_CONFLICT') {
        await this.load();this.errorState.set(problem);
      }
      return false;
    } finally {this.busyState.set(false);}
  }
  reset():void {this.current.set(null);this.draftsState.set({});this.pendingState.set(null);this.errorState.set(null);this.generation++;}
  clearError():void {this.errorState.set(null);}
  beginLifecycle():boolean {if(this.busy())return false;this.busyState.set(true);return true;}
  endLifecycle():void {this.busyState.set(false);}
}
