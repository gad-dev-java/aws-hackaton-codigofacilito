import { AfterViewInit, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { SessionFacade } from '../../core/session/session-facade';
import { FocusService } from '../../core/accessibility/focus.service';
import { OperationStatus } from '../../shared/operation-status';

@Component({selector:'app-prepare-page',imports:[RouterLink,OperationStatus],templateUrl:'./prepare-page.html'})
export class PreparePage implements AfterViewInit {
  readonly session=inject(SessionFacade);
  private readonly router=inject(Router);
  private readonly route=inject(ActivatedRoute);
  private readonly focus=inject(FocusService);
  readonly capture=signal(this.route.snapshot.queryParamMap.get('modo')==='captura');
  ngAfterViewInit():void {this.focus.heading();}
  showCapture():void {this.capture.set(true);this.session.clearError();this.focus.selector('#document-file');}
  async showExample():Promise<void> {
    if(this.session.credentials.access()){
      if(!this.session.snapshot() && !await this.session.load()){this.operationFailed();return;}
      if(!await this.session.useExample()){this.operationFailed();return;}
    }
    this.capture.set(false);this.session.clearError();this.focus.heading();
  }
  select(event:Event):void {
    const file=(event.target as HTMLInputElement).files?.[0]??null;
    if(!this.session.selectFile(file))this.focus.selector('#document-file');
  }
  fileSize():string {return Math.ceil((this.session.selectedFile()?.size??0)/1024)+' KiB';}
  async analyze():Promise<void> {
    if(await this.session.authorizeUpload())await this.afterAuthorization();
    else this.operationFailed();
  }
  async afterAuthorization():Promise<void> {
    if(this.session.snapshot()?.source.mode==='EXAMPLE'){this.capture.set(false);this.focus.heading();}
    else if(this.session.snapshot()?.source.document)await this.router.navigateByUrl('/procesando');
  }
  async start():Promise<void> {
    if(this.session.credentials.access()) {await this.router.navigateByUrl('/retomar');return;}
    if(await this.session.create()) await this.router.navigateByUrl('/responder/nombreCompleto');
    else this.operationFailed();
  }
  operationFailed():void {this.focus.selector(this.session.fileError()?'#document-file':'#operation-error');}
}
