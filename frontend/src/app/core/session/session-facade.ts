import { computed, DestroyRef, effect, inject, Injectable, signal, untracked } from '@angular/core';
import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { SessionApi } from '../api/session-api';
import { CredentialsStore } from './credentials-store';
import { BackendProblem, ExportResource, FieldId, SaveAnswerRequest, SessionSnapshot, UploadAuthorized, UploadRequest, RetryAnalysisRequest, UseExampleRequest } from '../api/api.models';
import { problemFrom } from '../api/problem';
import { DocumentUpload, describeFile } from '../documents/document-upload';
import { validate } from '../../shared/form/form-validator';

type Intent = {key:string;sessionId:string;kind:'SAVE';field:FieldId;body:SaveAnswerRequest}
  | {key:string;sessionId:string;kind:'EXPORT';revision:number}
  | {key:string;sessionId:string;kind:'UPLOAD';body:UploadRequest}
  | {key:string;sessionId:string;kind:'RETRY';body:RetryAnalysisRequest}
  | {key:string;sessionId:string;kind:'EXAMPLE';body:UseExampleRequest};
@Injectable({providedIn:'root'})
export class SessionFacade {
  private readonly api=inject(SessionApi);
  private readonly transport=inject(DocumentUpload);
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
  readonly guideReady=computed(()=>{
    const snapshot=this.snapshot();if(!snapshot || snapshot.guide.status!=='READY' || snapshot.guide.items.length!==6)return false;
    const document=snapshot.source.document,guide=snapshot.guide;
    const context=snapshot.source.mode==='EXAMPLE'
      ? guide.origin==='PREPARED' && document===null && guide.documentId===null
      : guide.origin==='GENERATED' && document?.status==='READY' && document.documentId===guide.documentId;
    return context && guide.items.every(item=>item.source.documentId===guide.documentId);
  });
  readonly hasDrafts=computed(()=>Object.keys(this.drafts()).length>0);
  private readonly generationState=signal(0);
  readonly operationVersion=this.generationState.asReadonly();
  private get generation():number {return this.generationState();}
  private set generation(value:number) {this.generationState.set(value);}
  readonly selectedFile=signal<File|null>(null);
  readonly fileError=signal('');
  readonly uploadPhase=signal<'IDLE'|'AUTHORIZING'|'AUTHORIZED'|'POSTING'|'RECEIVED'|'UNCERTAIN'|'EXPIRED'>('IDLE');
  readonly accessChanged=signal(false);
  private acceptedToken:string|null=null;
  private pendingToken:string|null=null;
  private retryTimer:ReturnType<typeof setTimeout>|null=null;
  private authorization:{grant:UploadAuthorized;file:File;token:string}|null=null;
  constructor(){
    let previous=this.credentials.access();
    effect(()=>{
      const access=this.credentials.access();
      untracked(()=>{
        if(previous && (previous.sessionId!==access?.sessionId || previous.token!==access?.token)){
          const obsolete=this.current()?.sessionId!==access?.sessionId || this.acceptedToken!==access?.token;
          const needsResolution=obsolete || this.hasDrafts() || !!this.pending() || !!this.authorization || !!this.selectedFile();
          this.generation++;if(obsolete)this.current.set(null);
          this.pendingState.set(null);this.pendingToken=null;
          this.authorization=null;this.uploadPhase.set('IDLE');this.busyState.set(false);
          // Keep an already accepted replacement snapshot; old drafts/file still need an explicit decision.
          this.accessChanged.set(needsResolution);
        }
        previous=access;
      });
    });
    inject(DestroyRef).onDestroy(()=>{if(this.retryTimer!==null)clearTimeout(this.retryTimer);});
  }
  acknowledgeAccessChange():void {
    if(this.busy())return;
    this.discardAll();this.accessChanged.set(false);this.errorState.set(null);
  }
  private startIntent(intent:Intent):void {
    this.pendingToken=this.credentials.access()?.token??null;this.pendingState.set(intent);
  }
  private contextCurrent(sessionId:string,token:string,generation:number):boolean {
    return this.credentials.access()?.sessionId===sessionId && this.credentials.access()?.token===token && this.generation===generation;
  }
  private rememberRetry(error:HttpErrorResponse):void{
    const value=error.headers.get('Retry-After'),delta=value!==null && /^\d+$/.test(value)?Number(value)*1000:Date.parse(value??'')-Date.now();
    const wait=Number.isFinite(delta)?Math.max(0,delta):0;
    if(this.retryTimer!==null)clearTimeout(this.retryTimer);
    this.retryAtState.set(wait>0?Date.now()+wait:0);
    if(wait>0)this.retryTimer=setTimeout(()=>{this.retryAtState.set(0);this.retryTimer=null;},Math.min(wait,2147483647));
  }
  accept(snapshot:SessionSnapshot):void {
    const access=this.credentials.access();
    if(access && access.sessionId!==snapshot.sessionId) return;
    const before=this.current();
    if(before?.sessionId===snapshot.sessionId && (before.revision>snapshot.revision
      || (before.revision===snapshot.revision && (Date.parse(before.updatedAt)>Date.parse(snapshot.updatedAt)
        || (Date.parse(before.updatedAt)===Date.parse(snapshot.updatedAt) && before.export?.status==='READY' && snapshot.export?.status!=='READY'))))) return;
    this.acceptedToken=this.credentials.access()?.token??null;this.current.set(snapshot);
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
  async create(mode:'EXAMPLE'|'UPLOAD'='EXAMPLE'):Promise<boolean> {
    if(this.busy() || this.pending() || this.credentials.access()) throw new Error('Ya existe un avance. Continúalo o confirma su borrado.');
    this.busyState.set(true);this.errorState.set(null);
    try {
      return navigator.locks?await navigator.locks.request('pasoclaro-create-session',()=>this.createLocked(mode)):await this.createLocked(mode);
    } catch(error) {this.errorState.set(await problemFrom(error));return false;}
    finally {this.busyState.set(false);}
  }
  private async createLocked(mode:'EXAMPLE'|'UPLOAD'):Promise<boolean> {
    this.credentials.refresh();
    if(this.credentials.access()) {
      this.errorState.set({status:409,code:'SESSION_EXISTS',detail:'Otra pestaña comenzó un avance. Puedes continuarlo sin reemplazar su acceso.',retryable:false});
      return false;
    }
    try {
      const response=await firstValueFrom(this.api.create(mode));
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
      if(this.credentials.access()?.sessionId!==access.sessionId || this.credentials.access()?.token!==access.token || generation!==this.generation) return false;
      if(generation===this.generation) this.accept(response.body!);
      return true;
    } catch(error) {
      if(this.credentials.access()?.sessionId!==access.sessionId || this.credentials.access()?.token!==access.token || generation!==this.generation)return false;
      this.errorState.set(await problemFrom(error));return false;
    }
  }
  selectFile(file:File|null):boolean {
    if(this.busy() || this.pending())return false;
    this.selectedFile.set(file);this.fileError.set('');this.authorization=null;this.uploadPhase.set('IDLE');this.errorState.set(null);
    if(!file)return false;
    try {describeFile(file,null);return true;}
    catch(error) {this.fileError.set(error instanceof Error?error.message:'Elige otro archivo.');return false;}
  }
  async authorizeUpload():Promise<boolean> {
    const file=this.selectedFile();
    if(!file || this.fileError() || this.busy() || this.pending() || this.accessChanged())return false;
    if(this.hasDrafts()) {
      this.errorState.set({status:409,code:'DRAFTS_PENDING',detail:'Conservamos tus cambios sin confirmar. Vuelve a las preguntas para guardarlos o decidir qué hacer antes de cambiar la captura.',retryable:false});return false;
    }
    if(!this.credentials.access() && !await this.create('UPLOAD'))return false;
    if(!this.snapshot() && !await this.load())return false;
    const snapshot=this.snapshot()!;
    const body=Object.freeze(describeFile(file,snapshot.source.document?.documentId??null));
    this.startIntent({kind:'UPLOAD',key:crypto.randomUUID(),sessionId:snapshot.sessionId,body});
    return this.execute();
  }
  private async uploadAuthorized(intent:Extract<Intent,{kind:'UPLOAD'}>):Promise<boolean> {
    const token=this.credentials.access()?.token,generation=this.generation;
    if(!token)return false;
    this.uploadPhase.set('AUTHORIZING');
    const response=await firstValueFrom(this.api.authorizeUpload(intent.sessionId,intent.body,intent.key));
    if(!this.contextCurrent(intent.sessionId,token,generation))return false;
    const grant=response.body!,file=this.selectedFile(),access=this.credentials.access();
    if(!file || !access || access.sessionId!==intent.sessionId) return false;
    this.accept(grant.session);this.pendingState.set(null);
    this.authorization={grant,file,token:access.token};
    if(response.headers.get('Idempotency-Replayed')==='true') {
      if(!await this.load())return false;
      const currentDocument=this.snapshot()?.source.document;
      if(currentDocument?.documentId!==grant.documentId){
        this.authorization=null;this.uploadPhase.set('IDLE');
        this.errorState.set({status:409,code:'DOCUMENT_CONFLICT',detail:'Otra captura está activa. Conservamos el archivo elegido; revisa el avance antes de cambiarlo.',retryable:false});
        return true;
      }
      if(currentDocument.status!=='AWAITING_UPLOAD'){
        this.authorization=null;this.uploadPhase.set('RECEIVED');return true;
      }
      this.uploadPhase.set(Date.parse(grant.upload.expiresAt)<=Date.now()?'EXPIRED':'AUTHORIZED');
      return true; // GET first; sending a recovered authorization requires an explicit action.
    }
    return this.transferAuthorized();
  }
  async sendAuthorized():Promise<boolean> {
    if(this.busy() || this.pending())return false;
    this.busyState.set(true);this.errorState.set(null);this.generation++;
    try {return await this.transferAuthorized();} finally {this.busyState.set(false);}
  }
  private async transferAuthorized():Promise<boolean> {
    const authorization=this.authorization;
    if(!authorization || this.credentials.access()?.token!==authorization.token
      || this.snapshot()?.source.document?.documentId!==authorization.grant.documentId)return false;
    if(Date.parse(authorization.grant.upload.expiresAt)<=Date.now()) {
      this.uploadPhase.set('EXPIRED');
      this.errorState.set({status:409,code:'UPLOAD_AUTHORIZATION_EXPIRED',detail:'La autorización venció. Puedes analizar el archivo otra vez para solicitar uno de los tres intentos disponibles.',retryable:false});
      return false;
    }
    const generation=this.generation,sessionId=authorization.grant.session.sessionId;
    this.uploadPhase.set('POSTING');
    try {
      await this.transport.send(authorization.grant,authorization.file);
      if(!this.contextCurrent(sessionId,authorization.token,generation))return false;
      this.uploadPhase.set('RECEIVED');
      await this.load();
      return true;
    } catch {
      if(!this.contextCurrent(sessionId,authorization.token,generation))return false;
      this.uploadPhase.set('UNCERTAIN');
      this.errorState.set({status:0,code:'UPLOAD_UNCERTAIN',detail:'No pudimos confirmar la subida. Conservamos el archivo. Consulta el avance antes de volver a enviarlo.',retryable:false});
      return true;
    }
  }
  private canChangeDocument():boolean {
    if(this.busy() || this.pending() || this.accessChanged())return false;
    if(this.hasDrafts()){
      this.errorState.set({status:409,code:'DRAFTS_PENDING',detail:'Conservamos tus cambios sin confirmar. Guárdalos o descártalos antes de cambiar la captura.',retryable:false});
      return false;
    }
    return !!this.snapshot() && !!this.credentials.access();
  }
  async retryAnalysis():Promise<boolean> {
    if(!this.canChangeDocument())return false;
    const snapshot=this.snapshot()!,doc=snapshot.source.document;
    if(doc?.status!=='FAILED' || !doc.problem?.retryable || !doc.problem.actions.includes('RETRY_ANALYSIS'))return false;
    this.startIntent({kind:'RETRY',key:crypto.randomUUID(),sessionId:snapshot.sessionId,
      body:Object.freeze({expectedDocumentId:doc.documentId})});
    return this.execute();
  }
  async useExample():Promise<boolean> {
    if(!this.canChangeDocument())return false;
    const snapshot=this.snapshot()!;
    if(snapshot.source.mode==='EXAMPLE' && this.guideReady())return true;
    this.startIntent({kind:'EXAMPLE',key:crypto.randomUUID(),sessionId:snapshot.sessionId,
      body:Object.freeze({expectedDocumentId:snapshot.source.document?.documentId??null})});
    return this.execute();
  }
  async save(field:FieldId):Promise<boolean> {
    if(this.accessChanged())return false;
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
    this.startIntent({kind:'SAVE',key:crypto.randomUUID(),sessionId:snapshot.sessionId,field,
      body:{value:raw,confirmed:true,expectedRevision:snapshot.revision}});
    return this.execute();
  }
  async export():Promise<boolean> {
    if(this.accessChanged())return false;
    if(this.busy() || this.pending() || this.hasDrafts()) throw new Error('Guarda o descarta los cambios antes de generar el PDF.');
    const snapshot=this.snapshot();
    if(!snapshot?.progress.canExport) return false;
    this.startIntent({kind:'EXPORT',key:crypto.randomUUID(),sessionId:snapshot.sessionId,revision:snapshot.revision});
    return this.execute();
  }
  retryPending():Promise<boolean> {
    if(this.busy() || Date.now()<this.retryAt()) return Promise.resolve(false);
    return this.execute();
  }
  private async execute():Promise<boolean> {
    const intent=this.pending();if(!intent)return false;
    const access=this.credentials.access();
    if(!access || access.sessionId!==intent.sessionId || access.token!==this.pendingToken || this.accessChanged())return false;
    this.busyState.set(true);this.errorState.set(null);this.generation++;
    const generation=this.generation;
    try {
      if(intent.kind==='UPLOAD')return await this.uploadAuthorized(intent);
      if(intent.kind==='RETRY' || intent.kind==='EXAMPLE'){
        const response=await firstValueFrom(intent.kind==='RETRY'
          ? this.api.retryAnalysis(intent.sessionId,intent.body,intent.key)
          : this.api.useExample(intent.sessionId,intent.body,intent.key));
        if(!this.contextCurrent(intent.sessionId,access.token,generation))return false;
        this.accept(response.body!);
        this.authorization=null;this.uploadPhase.set('IDLE');
        // Even a replayed response can describe an older document. GET is authoritative.
        if(!await this.load())return false;
        this.pendingState.set(null);return true;
      }
      const response= intent.kind==='SAVE'
        ? await firstValueFrom(this.api.save(intent.sessionId,intent.field,intent.body,intent.key))
        : await firstValueFrom(this.api.export(intent.sessionId,intent.revision,intent.key));
      if(!this.contextCurrent(intent.sessionId,access.token,generation))return false;
      if(intent.kind==='SAVE') {this.accept(response.body as SessionSnapshot);this.discardDraft(intent.field);}
      if(intent.kind==='EXPORT' || response.headers.get('Idempotency-Replayed')==='true') {
        if(!await this.load()) return false;
      }
      this.pendingState.set(null);
      return true;
    } catch(error) {
      const problem=await problemFrom(error);
      if(!this.contextCurrent(intent.sessionId,access.token,generation))return false;
      this.errorState.set(problem);
      const definitiveQuota=!!problem.limitScope && problem.limitScope!=='REQUEST_RATE' && !problem.retryable;
      const uncertain=!definitiveQuota && (problem.retryable || problem.status===0 || problem.status>=500);
      if(error instanceof HttpErrorResponse) {
        this.rememberRetry(error);
      }
      if(!uncertain) this.pendingState.set(null);
      if(problem.code==='REVISION_CONFLICT' || problem.code==='DOCUMENT_CONFLICT') {
        await this.load();this.errorState.set(problem);
      }
      return false;
    } finally {if(generation===this.generation)this.busyState.set(false);}
  }
  reset():void {this.acceptedToken=null;this.accessChanged.set(false);this.pendingToken=null;this.retryAtState.set(0);if(this.retryTimer!==null)clearTimeout(this.retryTimer);this.current.set(null);this.draftsState.set({});this.pendingState.set(null);this.errorState.set(null);this.selectedFile.set(null);this.fileError.set('');this.authorization=null;this.uploadPhase.set('IDLE');this.generation++;}
  clearError():void {this.errorState.set(null);}
  beginLifecycle():boolean {if(this.busy())return false;this.generation++;this.busyState.set(true);return true;}
  endLifecycle():void {this.busyState.set(false);}
}
