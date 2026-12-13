import { AfterViewInit, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CredentialsStore } from '../../core/session/credentials-store';
import { FocusService } from '../../core/accessibility/focus.service';
import { SessionActions } from '../../shared/session-actions';

@Component({selector:'app-home-page',imports:[RouterLink,SessionActions],templateUrl:'./home-page.html'})
export class HomePage implements AfterViewInit {
  readonly credentials=inject(CredentialsStore);
  private readonly focus=inject(FocusService);
  ngAfterViewInit():void {this.focus.heading();}
}
