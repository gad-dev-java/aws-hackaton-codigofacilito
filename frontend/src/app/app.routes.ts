import { inject } from '@angular/core';
import { CanActivateFn, CanDeactivateFn, Router, Routes } from '@angular/router';
import { FIELD_IDS, FieldId } from './core/api/api.models';
import { SessionFacade } from './core/session/session-facade';
import { SessionRecovery } from './core/session/session-recovery';
import { QuestionPage } from './features/form/question-page';

const sessionGuard:CanActivateFn=async(route)=>{
  const session=inject(SessionFacade),router=inject(Router),recovery=inject(SessionRecovery);
  if(!session.credentials.access())return router.parseUrl('/');
  if(!session.snapshot()) {
    const target=await recovery.resume();
    if(!target)return router.parseUrl('/retomar');
    if(target==='/avance-no-disponible')return router.parseUrl(target);
  }
  const snapshot=session.snapshot()!;
  if(snapshot.progress.currentStep==='PREPARATION'){
    const target=snapshot.source.document?'/procesando':'/preparar?modo=captura';
    if(route.routeConfig?.path!=='procesando')return router.parseUrl(target);
    if(!snapshot.source.document)return router.parseUrl(target);
  }

  if(route.params['fieldId'] && !FIELD_IDS.includes(route.params['fieldId'] as FieldId))
    return router.parseUrl('/responder/'+(snapshot.progress.currentFieldId??'nombreCompleto'));
  if(route.routeConfig?.path==='revision' && !snapshot.progress.canExport)
    return router.parseUrl('/responder/'+snapshot.progress.currentFieldId);
  if(route.routeConfig?.path==='resultado' && snapshot.export?.status!=='READY')return router.parseUrl('/revision');
  return true;
};
const leaveQuestion:CanDeactivateFn<QuestionPage>=(page,_route,_state,next)=>page.canLeave(next.url);
export const routes:Routes=[
  {path:'',loadComponent:()=>import('./features/home/home-page').then(m=>m.HomePage),pathMatch:'full'},
  {path:'preparar',loadComponent:()=>import('./features/prepare/prepare-page').then(m=>m.PreparePage)},
  {path:'procesando',loadComponent:()=>import('./features/processing/processing-page').then(m=>m.ProcessingPage),canActivate:[sessionGuard]},
  {path:'retomar',loadComponent:()=>import('./features/resume/resume-page').then(m=>m.ResumePage)},
  {path:'avance-no-disponible',loadComponent:()=>import('./features/unavailable/unavailable-page').then(m=>m.UnavailablePage)},
  {path:'responder/:fieldId',component:QuestionPage,canActivate:[sessionGuard],canDeactivate:[leaveQuestion]},
  {path:'revision',loadComponent:()=>import('./features/review/review-page').then(m=>m.ReviewPage),canActivate:[sessionGuard]},
  {path:'resultado',loadComponent:()=>import('./features/result/result-page').then(m=>m.ResultPage),canActivate:[sessionGuard]},
  {path:'**',redirectTo:''},
];
