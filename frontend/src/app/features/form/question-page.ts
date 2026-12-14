import { Component, computed, DestroyRef, HostListener, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FieldId, FIELD_IDS } from '../../core/api/api.models';
import { SessionFacade } from '../../core/session/session-facade';
import { FocusService } from '../../core/accessibility/focus.service';
import { AnnouncementService } from '../../core/accessibility/announcement.service';
import { OperationStatus } from '../../shared/operation-status';
import { graphemeCount, normalizeValue, validate } from '../../shared/form/form-validator';

@Component({selector:'app-question-page',imports:[ReactiveFormsModule,OperationStatus,RouterLink],templateUrl:'./question-page.html'})
export class QuestionPage {
  readonly session=inject(SessionFacade);
  private readonly route=inject(ActivatedRoute);
  private readonly router=inject(Router);
  private readonly focus=inject(FocusService);
  private readonly announce=inject(AnnouncementService);
  private readonly destroy=inject(DestroyRef);
  readonly id=signal<FieldId>('nombreCompleto');
  readonly field=computed(()=>this.session.snapshot()!.form.fields.find(f=>f.id===this.id())!);
  readonly explanation=computed(()=>this.session.guideReady()?this.session.snapshot()!.guide.items.find(f=>f.fieldId===this.id())??null:null);
  readonly control=new FormControl<string|null>(null);
  readonly validationMessage=signal('');
  readonly leaveTarget=signal<string|null>(null);
  readonly count=signal(0);
  private allowLeave=false;
  constructor() {
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe(params=>{
      this.id.set(params.get('fieldId') as FieldId);
      this.control.setValue(this.session.value(this.id()),{emitEvent:false});
      this.validationMessage.set('');
      this.count.set(graphemeCount(normalizeValue(this.control.value??'')));
      this.focus.heading();
    });
    this.control.valueChanges.pipe(takeUntilDestroyed()).subscribe(value=>{
      this.session.setDraft(this.id(),value);this.validationMessage.set('');
      this.count.set(graphemeCount(normalizeValue(value??'')));
    });
  }
  @HostListener('window:beforeunload',['$event'])
  beforeUnload(event:BeforeUnloadEvent):void {
    if(this.session.hasDrafts() || this.session.pending()) {event.preventDefault();event.returnValue='';}
  }
  canLeave(url:string):boolean {
    if(this.allowLeave)return true;
    if(this.session.pending() || this.session.busy()) return false;
    if(Object.hasOwn(this.session.drafts(),this.id())) {
      this.leaveTarget.set(url);this.focus.selector('#leave-decision');return false;
    }
    return true;
  }
  interceptRaw(event:ClipboardEvent|DragEvent|InputEvent):void {
    const raw=event instanceof ClipboardEvent?event.clipboardData?.getData('text/plain')
      :event instanceof DragEvent?event.dataTransfer?.getData('text/plain'):(event as InputEvent).data;
    if(raw && /[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/u.test(raw)) {
      event.preventDefault();this.validationMessage.set('Pega una sola línea, sin saltos ni caracteres de control.');
      this.announce.say(this.validationMessage(),true);
    }
  }
  async save(omit=false):Promise<void> {
    if(this.session.pending() || this.session.busy() || !this.session.guideReady())return;
    if(omit) {this.control.setValue(null,{emitEvent:false});this.session.setDraft(this.id(),null);}
    const result=validate(this.field(),this.control.value);
    if(!result.valid) {
      this.validationMessage.set(result.message!);
      this.focus.selector(this.field().kind==='TEXT'?'#answer-text':'input[type=radio]');return;
    }
    if(await this.session.save(this.id())) {
      await this.afterSave();
    } else this.saveFailed();
  }
  saveFailed():void {
    const problem=this.session.error();
    const error=problem?.status===422 && Array.isArray(problem.errors)
      ?problem.errors.find(item=>item && item.fieldId===this.id() && typeof item.message==='string' && item.message.trim())
      :undefined;
    if(error) {
      this.validationMessage.set(error.message);
      this.control.setErrors({server:error.message});
      // Focus announces the associated description for initial requests and retries alike.
      this.focus.selector(this.field().kind==='TEXT'?'#answer-text':'input[type=radio]');
    } else this.focus.selector('#operation-error');
  }
  async afterSave():Promise<void> {
    this.announce.say('Respuesta guardada.');
    const target=this.leaveTarget();
    if(target) {await this.go(target);return;}
    if(this.route.snapshot.queryParamMap.get('volver')==='revision') {
      await this.go('/revision?enfoque='+this.id());return;
    }
    const next=FIELD_IDS[FIELD_IDS.indexOf(this.id())+1];
    await this.go(next?'/responder/'+next:'/revision');
  }
  async back():Promise<void> {
    const target=this.route.snapshot.queryParamMap.get('volver')==='revision'?'/revision?enfoque='+this.id()
      :FIELD_IDS.indexOf(this.id())>0?'/responder/'+FIELD_IDS[FIELD_IDS.indexOf(this.id())-1]:'/';
    if(this.canLeave(target))await this.go(target);
  }
  async discardAndLeave():Promise<void> {
    this.session.discardDraft(this.id());await this.go(this.leaveTarget()??'/revision');
  }
  async useSaved():Promise<void> {
    this.session.discardDraft(this.id());this.session.clearError();
    this.control.setValue(this.session.snapshot()?.answers[this.id()]?.value??null,{emitEvent:false});
    await this.afterSave();
  }
  keepEditing():void {this.leaveTarget.set(null);this.focus.selector(this.field().kind==='TEXT'?'#answer-text':'input[type=radio]');}
  private async go(target:string):Promise<void> {
    this.allowLeave=true;await this.router.navigateByUrl(target);this.allowLeave=false;this.leaveTarget.set(null);
  }
}
