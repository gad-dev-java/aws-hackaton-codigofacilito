import { AfterViewInit, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { SessionFacade } from '../../core/session/session-facade';
import { FocusService } from '../../core/accessibility/focus.service';
import { OperationStatus } from '../../shared/operation-status';
import { FieldId } from '../../core/api/api.models';

@Component({selector:'app-review-page',imports:[RouterLink,OperationStatus],templateUrl:'./review-page.html'})
export class ReviewPage implements AfterViewInit {
  readonly session=inject(SessionFacade);
  private readonly router=inject(Router);
  private readonly route=inject(ActivatedRoute);
  private readonly focus=inject(FocusService);
  readonly reviewed=signal(false);
  ngAfterViewInit():void {
    const field=this.route.snapshot.queryParamMap.get('enfoque');
    if(field && this.session.snapshot()?.form.fields.some(f=>f.id===field)) this.focus.selector('#editar-'+field);
    else this.focus.heading();
  }
  isDraft(id:FieldId):boolean {return Object.hasOwn(this.session.drafts(),id);}
  async finish():Promise<void> {
    if(!this.reviewed() || this.session.hasDrafts() || this.session.pending() || !this.session.guideReady())return;
    if(await this.session.export())await this.router.navigateByUrl('/resultado');
    else this.operationFailed();
  }
  operationFailed():void {
    if(this.session.error()?.code==='REVISION_CONFLICT')this.reviewed.set(false);
    this.focus.selector('#operation-error');
  }
  async exported():Promise<void> {await this.router.navigateByUrl('/resultado');}
}
