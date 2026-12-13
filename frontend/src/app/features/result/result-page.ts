import { AfterViewInit, Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { SessionFacade } from '../../core/session/session-facade';
import { PdfDownload } from '../../core/api/pdf-download';
import { problemFrom } from '../../core/api/problem';
import { FocusService } from '../../core/accessibility/focus.service';
import { SessionActions } from '../../shared/session-actions';
import { SessionRecovery } from '../../core/session/session-recovery';

@Component({selector:'app-result-page',imports:[RouterLink,SessionActions],templateUrl:'./result-page.html'})
export class ResultPage implements AfterViewInit {
  readonly session=inject(SessionFacade);
  private readonly pdf=inject(PdfDownload);
  private readonly focus=inject(FocusService);
  private readonly recovery=inject(SessionRecovery);
  private readonly router=inject(Router);
  readonly downloading=signal(false);
  readonly message=signal('');
  ngAfterViewInit():void {this.focus.heading();}
  async download():Promise<void> {
    const snapshot=this.session.snapshot();
    const resource=snapshot?.export?.resource;if(!resource || !snapshot || this.downloading())return;
    const sessionId=snapshot.sessionId;
    this.downloading.set(true);this.message.set('');
    try {await this.pdf.download(resource);}
    catch(error) {
      const problem=await problemFrom(error);
      if(this.recovery.unavailableFor(problem,sessionId)) {
        await this.router.navigateByUrl('/avance-no-disponible');
      } else if(this.session.credentials.access()?.sessionId===sessionId && this.session.snapshot()?.sessionId===sessionId) {
        this.message.set(problem.detail);this.focus.selector('#download-error');
      }
    }
    finally {this.downloading.set(false);}
  }
}
