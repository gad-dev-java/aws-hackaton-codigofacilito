import { Component, inject, output } from '@angular/core';
import { SessionFacade } from '../core/session/session-facade';

@Component({
  selector:'app-operation-status',
  template:`
    @if(session.busy()) { <p class="notice" role="status">Un momento: estamos confirmando la operación…</p> }
    @if(session.error(); as error) {
      <section class="error-box" tabindex="-1" id="operation-error" aria-labelledby="operation-error-title">
        <h2 id="operation-error-title">No pudimos completar este paso</h2>
        <p>{{error.detail}}</p>
        @if(session.pending()) {
          <p>Tu respuesta todavía está pendiente de confirmación. Reintentaremos la misma operación.</p>
          <button class="button-secondary" [disabled]="session.busy()" (click)="retry()">Reintentar confirmación</button>
        }
      </section>
    }
  `,
})
export class OperationStatus {
  readonly session=inject(SessionFacade);
  readonly confirmed=output<void>();
  async retry():Promise<void> {if(await this.session.retryPending())this.confirmed.emit();}
}
