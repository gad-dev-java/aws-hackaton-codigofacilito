import { AfterViewInit, Component, inject, OnInit, PendingTasks, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router,RouterLink } from '@angular/router';
import { SessionRecovery } from '../../core/session/session-recovery';
import { FocusService } from '../../core/accessibility/focus.service';
import { SessionActions } from '../../shared/session-actions';

@Component({selector:'app-resume-page',imports:[RouterLink,DatePipe,SessionActions],templateUrl:'./resume-page.html'})
export class ResumePage implements OnInit,AfterViewInit {
  readonly recovery=inject(SessionRecovery);
  readonly target=signal<string|null>(null);
  private readonly router=inject(Router);
  private readonly focus=inject(FocusService);
  private readonly tasks=inject(PendingTasks);
  ngOnInit():void {void this.tasks.run(()=>this.check());}
  ngAfterViewInit():void {this.focus.heading();}
  async check():Promise<void> {
    const target=await this.recovery.resume();
    if(target==='/avance-no-disponible') {await this.router.navigateByUrl(target);return;}
    this.target.set(target);
  }
  async continue():Promise<void> {const target=this.target();if(target)await this.router.navigateByUrl(target);}
}
