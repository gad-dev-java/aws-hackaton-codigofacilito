import { AfterViewInit, Component, computed, DestroyRef, effect, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { SessionFacade } from '../../core/session/session-facade';
import { DocumentPolling } from '../../core/documents/document-polling';
import { FocusService } from '../../core/accessibility/focus.service';
import { AnnouncementService } from '../../core/accessibility/announcement.service';
import { OperationStatus } from '../../shared/operation-status';
@Component({selector:'app-processing-page',imports:[RouterLink,OperationStatus],providers:[DocumentPolling],templateUrl:'./processing-page.html'})
export class ProcessingPage implements AfterViewInit {
  readonly session=inject(SessionFacade);
  readonly polling=inject(DocumentPolling);
  private readonly router=inject(Router);
  private readonly focus=inject(FocusService);
  private readonly announce=inject(AnnouncementService);
  readonly document=computed(()=>this.session.snapshot()?.source.document??null);
  readonly ready=computed(()=>this.document()?.status==='READY' && this.session.guideReady());
  readonly stage=computed(()=>{
    const status=this.document()?.status;
    if(this.ready())return 'Tu formulario está listo';
    if(status==='REJECTED' || status==='FAILED')return 'No pudimos preparar esta captura';
    if(status==='ANALYZING')return 'Reconociendo el formulario';
    if(status==='PREPARING_GUIDE')return 'Preparando las explicaciones';
    if(this.session.uploadPhase()==='POSTING' || this.session.uploadPhase()==='AUTHORIZING')return 'Subiendo archivo';
    if(status==='AWAITING_UPLOAD' && this.session.uploadPhase()!=='RECEIVED')return 'Esperando confirmación del archivo';
    return 'Archivo recibido; reconocimiento pendiente';
  });
  private lastStage=this.stage();
  constructor(){
    effect(()=>{
      this.session.operationVersion();this.session.credentials.access();this.document();this.session.busy();
      this.polling.start();
    });
    effect(()=>{
      const stage=this.stage();
      if(stage!==this.lastStage){this.lastStage=stage;this.announce.say(stage);}
    });
    inject(DestroyRef).onDestroy(()=>this.polling.stop());
  }
  ngAfterViewInit():void {this.focus.heading();}
  nextPath():string {
    const progress=this.session.snapshot()?.progress;
    return progress?.currentStep==='RESULT'?'/resultado':progress?.currentStep==='REVIEW'?'/revision':'/responder/'+(progress?.currentFieldId??'nombreCompleto');
  }
  consult():void {if(Date.now()>=this.polling.retryAt())this.polling.consult();}
  async sendAuthorized():Promise<void> {await this.session.sendAuthorized();}
  async retryAnalysis():Promise<void>{
    if(!await this.session.retryAnalysis())this.failed();
    else this.focus.heading();
  }
  async useExample():Promise<void>{
    if(!await this.session.useExample())this.failed();
    else await this.afterOperation();
  }
  async afterOperation():Promise<void>{
    if(this.session.snapshot()?.source.mode==='EXAMPLE')await this.router.navigateByUrl('/preparar');
    else this.focus.heading();
  }
  failed():void {this.focus.selector('#operation-error');}
}
