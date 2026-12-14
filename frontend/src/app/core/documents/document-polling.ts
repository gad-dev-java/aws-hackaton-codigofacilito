import { HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { Subscription } from 'rxjs';
import { BackendProblem } from '../api/api.models';
import { SessionApi } from '../api/session-api';
import { problemFrom } from '../api/problem';
import { SessionFacade } from '../session/session-facade';

@Injectable()
export class DocumentPolling {
  private readonly api=inject(SessionApi);
  private readonly session=inject(SessionFacade);
  readonly waiting=signal(false);
  readonly timedOut=signal(false);
  readonly error=signal<BackendProblem|null>(null);
  private request:Subscription|null=null;
  private timer:ReturnType<typeof setTimeout>|null=null;
  private deadline:ReturnType<typeof setTimeout>|null=null;
  private generation=0;
  private started=0;
  private context='';
  private currentContext():string {
    const access=this.session.credentials.access(),doc=this.session.snapshot()?.source.document;
    return access && doc ? access.sessionId+'|'+access.token+'|'+doc.documentId+'|'+this.session.operationVersion():'';
  }
  start():void {
    const doc=this.session.snapshot()?.source.document;
    if(doc && ['READY','REJECTED','FAILED'].includes(doc.status)){this.stop();return;}
    const context=this.currentContext();
    if(!context || this.session.busy()) {this.stop();return;}
    if(context===this.context)return;
    this.stop();this.context=context;this.started=Date.now();this.timedOut.set(false);this.error.set(null);
    const generation=this.generation;
    this.deadline=setTimeout(()=>{
      if(generation!==this.generation)return;
      this.stop();this.timedOut.set(true);
    },120000);
    this.read(true);
  }
  consult():void {
    if(Date.now()<this.retryAt() || this.waiting())return;
    this.stop();this.context=this.currentContext();this.error.set(null);
    if(this.context)this.read(false);
  }
  stop():void {
    this.generation++;this.context='';this.request?.unsubscribe();this.request=null;
    if(this.timer!==null)clearTimeout(this.timer);
    if(this.deadline!==null)clearTimeout(this.deadline);
    this.timer=null;this.deadline=null;this.waiting.set(false);
  }
  private read(automatic:boolean):void {
    const access=this.session.credentials.access(),context=this.context,generation=this.generation;
    if(!access || !context || context!==this.currentContext() || this.session.busy()) {this.stop();return;}
    this.waiting.set(true);
    this.request=this.api.get(access.sessionId).subscribe({
      next:response=>{
        if(generation!==this.generation || context!==this.currentContext())return;
        this.waiting.set(false);this.session.accept(response.body!);this.error.set(null);
        const doc=this.session.snapshot()?.source.document;
        const pending=doc && !['READY','REJECTED','FAILED'].includes(doc.status);
        if(!pending) {this.stop();this.timedOut.set(false);return;}
        if(!automatic)return;
        if(Date.now()-this.started>=120000) {this.stop();this.timedOut.set(true);return;}
        const seconds=Math.max(1,Math.min(30,response.body?.pollAfterSeconds??2));
        this.timer=setTimeout(()=>this.read(true),seconds*1000);
      },
      error:async error=>{
        if(generation!==this.generation || context!==this.currentContext())return;
        const problem=await problemFrom(error);
        if(generation!==this.generation || context!==this.currentContext())return;
        this.waiting.set(false);this.stop();this.error.set(problem);
        if(error instanceof HttpErrorResponse){
          const delta=Number(error.headers.get('Retry-After'));
          if(Number.isFinite(delta) && delta>0)this.retryAt.set(Date.now()+delta*1000);
        }
      },
    });
  }
  readonly retryAt=signal(0);
}
