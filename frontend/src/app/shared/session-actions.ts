import { Component, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';
import { SessionRecovery } from '../core/session/session-recovery';
import { FocusService } from '../core/accessibility/focus.service';

@Component({selector:'app-session-actions',template:`
  @if(recovery.session.credentials.access()) {
    @if(!confirming()) {
      <button id="delete-trigger" class="button-quiet" [disabled]="recovery.session.busy()" (click)="ask()">{{target()==='/preparar'?'Comenzar otra prueba':'Borrar mi avance'}}</button>
    } @else {
      <section class="card decision" id="delete-decision" tabindex="-1" aria-labelledby="delete-title">
        <h2 id="delete-title">¿Quieres borrar este avance?</h2>
        <p>Se perderán las respuestas guardadas y los cambios pendientes. No podrás retomar este avance. Los PDF ya descargados seguirán en tu dispositivo.</p>
        @if(recovery.deleteError(); as error) {<p class="error">{{error.detail}} El acceso se conserva para reintentar el borrado.</p>}
        <div class="actions">
          <button class="button-secondary" [disabled]="recovery.session.busy()" (click)="cancel()">Cancelar</button>
          <button class="button" [disabled]="recovery.session.busy()" (click)="confirm()">{{recovery.session.busy()?'Borrando…':'Sí, borrar mi avance'}}</button>
        </div>
      </section>
    }
  }
`})
export class SessionActions {
  readonly recovery=inject(SessionRecovery);
  readonly target=input('/');
  readonly confirming=signal(false);
  private readonly focus=inject(FocusService);
  private readonly router=inject(Router);
  ask():void {this.confirming.set(true);this.focus.selector('#delete-decision');}
  cancel():void {this.confirming.set(false);this.focus.selector('#delete-trigger');}
  async confirm():Promise<void> {
    if(await this.recovery.remove()) {this.confirming.set(false);await this.router.navigateByUrl(this.target());}
    else this.focus.selector('#delete-decision');
  }
}
