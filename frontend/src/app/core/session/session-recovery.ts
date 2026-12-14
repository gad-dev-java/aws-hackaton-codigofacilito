import { inject, Injectable, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { SessionFacade } from './session-facade';
import { SessionApi } from '../api/session-api';
import { BackendProblem } from '../api/api.models';
import { problemFrom } from '../api/problem';

@Injectable({providedIn:'root'})
export class SessionRecovery {
  readonly session=inject(SessionFacade);
  private readonly api=inject(SessionApi);
  readonly busy=signal(false);
  readonly reason=signal('No se pudo recuperar este avance. Puedes comenzar otro ejemplo.');
  readonly deleteError=signal<BackendProblem|null>(null);
  terminal(error:BackendProblem|null):boolean {
    return !!error && (error.status===410 || error.status===401 || error.code==='SESSION_NOT_FOUND');
  }
  unavailable(error:BackendProblem):void {
    this.reason.set(error.status===410?error.detail:'No se pudo recuperar este avance con el acceso de este navegador.');
    this.session.credentials.clear();this.session.reset();
  }
  unavailableFor(error:BackendProblem,sessionId:string):boolean {
    if(!this.terminal(error) || this.session.credentials.access()?.sessionId!==sessionId)return false;
    this.unavailable(error);return true;
  }
  async resume():Promise<string|null> {
    if(!this.session.credentials.access())return '/avance-no-disponible';
    if(this.busy())return null;
    this.busy.set(true);
    try {
      if(!await this.session.load()) {
        const error=this.session.error();
        if(this.terminal(error)) {this.unavailable(error!);return '/avance-no-disponible';}
        return null;
      }
      const pending=this.session.pending();
      if(pending?.kind==='SAVE')return '/responder/'+pending.field;
      if(pending?.kind==='EXPORT')return '/revision';
      const snapshot=this.session.snapshot()!,progress=snapshot.progress;
      if(pending?.kind==='UPLOAD' || pending?.kind==='RETRY' || pending?.kind==='EXAMPLE' || progress.currentStep==='PREPARATION')return snapshot.source.document?'/procesando':'/preparar?modo=captura';
      return progress.currentStep==='RESULT'?'/resultado':progress.currentStep==='REVIEW'?'/revision':'/responder/'+progress.currentFieldId;
    } finally {this.busy.set(false);}
  }
  async remove():Promise<boolean> {
    const access=this.session.credentials.access();if(!access)return true;
    if(!this.session.beginLifecycle())return false;
    this.deleteError.set(null);
    try {
      await firstValueFrom(this.api.delete(access.sessionId));
      if(this.session.credentials.access()?.sessionId!==access.sessionId || this.session.credentials.access()?.token!==access.token)return false;
      this.session.credentials.clear();this.session.reset();return true;
    } catch(error) {
      const problem=await problemFrom(error);
      if(this.terminal(problem)) {this.unavailable(problem);return true;}
      this.deleteError.set(problem);return false;
    } finally {this.session.endLifecycle();}
  }
}
