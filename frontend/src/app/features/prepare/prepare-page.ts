import { AfterViewInit, Component, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { SessionFacade } from '../../core/session/session-facade';
import { FocusService } from '../../core/accessibility/focus.service';
import { OperationStatus } from '../../shared/operation-status';

@Component({selector:'app-prepare-page',imports:[RouterLink,OperationStatus],templateUrl:'./prepare-page.html'})
export class PreparePage implements AfterViewInit {
  readonly session=inject(SessionFacade);
  private readonly router=inject(Router);
  private readonly focus=inject(FocusService);
  ngAfterViewInit():void {this.focus.heading();}
  async start():Promise<void> {
    if(this.session.credentials.access()) {await this.router.navigateByUrl('/retomar');return;}
    if(await this.session.create()) await this.router.navigateByUrl('/responder/nombreCompleto');
    else this.operationFailed();
  }
  operationFailed():void {this.focus.selector('#operation-error');}
}
