import { Component, computed, inject, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FieldId } from '../core/api/api.models';
import { SessionFacade } from '../core/session/session-facade';

@Component({
  selector:'app-operation-status',
  imports:[RouterLink],
  template:`
    @if(session.accessChanged()){
      <section class="notice" tabindex="-1" id="access-change" aria-labelledby="access-change-title">
        <h2 id="access-change-title">El acceso cambió en otra pestaña</h2>
        <p>Conservamos el archivo y tus cambios sin confirmar en esta pestaña. No los enviaremos con el nuevo acceso.</p>
        <button class="button-secondary" (click)="session.acknowledgeAccessChange()">Descartar los cambios del avance anterior</button>
      </section>
    }
    @if(session.busy() && showBusy()) { <p class="notice" role="status">Un momento: estamos confirmando la operación…</p> }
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
        @if(error.code==='DRAFTS_PENDING'){
          <p>Tus cambios sin confirmar siguen en esta pestaña.</p>
          @if(draftField(); as field){<a class="button-secondary" [routerLink]="['/responder',field]">Volver a mis cambios</a>}
          <button class="button-quiet" (click)="discardDrafts()">Descartar cambios sin confirmar</button>
        }
        @if(session.pending()) {
          <p>{{session.pending()?.kind === 'UPLOAD' ? 'La autorización sigue pendiente. Consultaremos la misma operación; el archivo no se enviará automáticamente otra vez.' : session.pending()?.kind === 'RETRY' || session.pending()?.kind === 'EXAMPLE' ? 'El cambio sigue pendiente. Consultaremos la misma operación sin crear otro intento.' : 'Tu respuesta todavía está pendiente de confirmación. Reintentaremos la misma operación.'}}</p>
          <button class="button-secondary" [disabled]="session.busy() || session.retryAt()>0" (click)="retry()">Reintentar confirmación</button>
        }
      </section>
    }
  `,
})
export class OperationStatus {
  readonly session=inject(SessionFacade);
  readonly showBusy=input(true);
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
  readonly draftField=computed(()=>Object.keys(this.session.drafts())[0]??null);
  discardDrafts():void{this.session.discardAll();this.session.clearError();}
  readonly confirmed=output<void>();
  readonly failed=output<void>();
  async retry():Promise<void> {
    if(await this.session.retryPending())this.confirmed.emit();
    else this.failed.emit();
  }
}
