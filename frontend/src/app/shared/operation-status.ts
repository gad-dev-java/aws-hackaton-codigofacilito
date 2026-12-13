import { Component, computed, inject, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FieldId } from '../core/api/api.models';
import { SessionFacade } from '../core/session/session-facade';

@Component({
  selector:'app-operation-status',
  imports:[RouterLink],
  template:`
    @if(session.busy()) { <p class="notice" role="status">Un momento: estamos confirmando la operación…</p> }
    @if(session.error(); as error) {
      <section class="error-box" tabindex="-1" id="operation-error" aria-labelledby="operation-error-title"
        [attr.aria-describedby]="fieldErrors().length ? 'operation-error-detail operation-field-errors' : 'operation-error-detail'">
        <h2 id="operation-error-title">No pudimos completar este paso</h2>
        <p id="operation-error-detail">{{error.detail}}</p>
        @if(fieldErrors().length) {
          <ul id="operation-field-errors">
            @for(item of fieldErrors(); track $index) {
              <li>@if(item.fieldId) {
                <a [routerLink]="['/responder',item.fieldId]" [queryParams]="{volver:'revision'}">Corregir {{item.label}}: {{item.message}}</a>
              } @else { {{item.message}} }</li>
            }
          </ul>
        }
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
  readonly inlineFieldId=input<FieldId|null>(null);
  readonly fieldErrors=computed(()=>{
    const errors=this.session.error()?.errors;
    if(!Array.isArray(errors))return [];
    return errors.filter(item=>item && typeof item.message==='string' && (!this.inlineFieldId() || item.fieldId!==this.inlineFieldId()))
      .map(item=>{
        const field=this.session.snapshot()?.form.fields.find(field=>field.id===item.fieldId);
        return {fieldId:field?.id??null,label:field?.label??null,message:item.message};
      });
  });
  readonly confirmed=output<void>();
  readonly failed=output<void>();
  async retry():Promise<void> {
    if(await this.session.retryPending())this.confirmed.emit();
    else this.failed.emit();
  }
}
