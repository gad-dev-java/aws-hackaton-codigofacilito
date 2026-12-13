import { AfterViewInit,Component,inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SessionRecovery } from '../../core/session/session-recovery';
import { FocusService } from '../../core/accessibility/focus.service';
@Component({selector:'app-unavailable-page',imports:[RouterLink],template:`
  <p class="eyebrow">Comencemos de nuevo</p>
  <h1 tabindex="-1">Este avance ya no está disponible.</h1>
  <p class="lead">{{recovery.reason()}}</p>
  <p>No mostraremos respuestas ni documentos de ese avance.</p>
  <a routerLink="/preparar" class="button">Comenzar otro ejemplo</a>
`})
export class UnavailablePage implements AfterViewInit {
  readonly recovery=inject(SessionRecovery);
  private readonly focus=inject(FocusService);
  ngAfterViewInit():void {this.focus.heading();}
}
