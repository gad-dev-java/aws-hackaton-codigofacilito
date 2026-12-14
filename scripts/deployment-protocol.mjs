import {check} from './document-toolkit.mjs';
export const DRAIN_MILLISECONDS=225000;
/** Stateful operator protocol. Ports implement audited AWS calls; no public endpoint executes this. */
export async function publishProtocol(phase,record,ports){
  const save=async()=>ports.save(record);
  const verified=await ports.verifyArtifact();
  check(verified.featureSet?.includes('002') && verified.result==='PASS','APPROVED_ARTIFACT_REQUIRED');
  if(record.sourceRevision)check(record.sourceRevision===verified.sourceRevision,'DEPLOYMENT_RECORD_REVISION');
  else record.sourceRevision=verified.sourceRevision;
  try{
    if(phase==='Prepare'){
      check(!record.paused,'ALREADY_PAUSED_USE_RECOVER');
      const current=await ports.current();
      record.previous=current;
      if(current.sourceRevision===record.sourceRevision && current.hasWorker){
        check((await ports.audit(false)).result==='PASS','IDEMPOTENT_DEPLOYMENT_AUDIT');
        await ports.verifyWeb();record.phase='LIVE';record.everLive=true;await save();return record;
      }
      record.disabledChangeSet=await ports.prepare(false);
      check((await ports.auditChangeSet(record.disabledChangeSet,'Disabled')).result==='CHANGESET_PASS','DISABLED_CHANGESET_REVIEW');
      record.phase='PREPARED';await save();return record;
    }
    if(phase==='Recover'){
      // Recovery always restores this approved compatible candidate. Never start an old001 writer after002 was live.
      if(record.everLive){await ports.pause(record);record.paused=true;record.pausedAt=ports.now();await save();}
      else if(record.paused)await ports.assertLock(record);
      record.disabledChangeSet=await ports.prepare(false);
      check((await ports.auditChangeSet(record.disabledChangeSet,'Disabled')).result==='CHANGESET_PASS','RECOVERY_CHANGESET_REVIEW');
      record.phase='PREPARED';await save();phase='Apply';
    }
    if(phase==='Apply'){
      check(['PREPARED','PAUSED','COMPATIBLE'].includes(record.phase),'PREPARE_BEFORE_APPLY');
      const review=await ports.review();
      check(review.result==='PASS' && review.sourceRevision===record.sourceRevision && review.review?.approved===true
        && review.guide?.items?.length===6 && review.provenance==='AWS_RELEASE_PREPARATION','REVIEWED_EXPLANATIONS_REQUIRED');
      if(!record.paused){
        await ports.pause(record);record.paused=true;record.pausedAt=ports.now();record.phase='PAUSED';await save();
      }
      await ports.assertLock(record);await ports.disableEvents();
      const remaining=Math.max(0,record.pausedAt+DRAIN_MILLISECONDS-ports.now());
      if(remaining)await ports.wait(remaining);
      await ports.assertLock(record);
      const drained=await ports.invalidatePending();
      check(drained.liveLeases===0,'LIVE_WORKER_LEASES');
      record.drained=drained;await save();
      if(record.phase!=='COMPATIBLE'){
        check((await ports.auditChangeSet(record.disabledChangeSet,'Disabled')).result==='CHANGESET_PASS','CHANGESET_CHANGED');
        await ports.execute(record.disabledChangeSet);await ports.waitStack();
        record.phase='COMPATIBLE';await save();
      }
      check((await ports.audit(true)).result==='STAGED_PASS','COMPATIBLE_FUNCTIONS_REQUIRED');
      await ports.publishAssets();await ports.publishWeb(record);await ports.verifyWeb();
      record.enabledChangeSet=await ports.prepare(true);
      check((await ports.auditChangeSet(record.enabledChangeSet,'EnableOnly')).result==='CHANGESET_PASS','ENABLE_ONLY_CHANGESET_REVIEW');
      record.phase='STAGED';record.failure=null;await save();return record;
    }
    if(phase==='Enable'){
      check(record.phase==='STAGED' && record.paused,'STAGED_REVIEW_REQUIRED');
      await ports.assertLock(record);
      const reviewed=await ports.review();
      check(reviewed.sourceRevision===record.sourceRevision && reviewed.review?.approved===true,'REVIEW_CHANGED_BEFORE_ENABLE');
      check((await ports.audit(true)).result==='STAGED_PASS','FUNCTIONS_CHANGED_BEFORE_ENABLE');
      check((await ports.auditChangeSet(record.enabledChangeSet,'EnableOnly')).result==='CHANGESET_PASS','ENABLE_CHANGESET_CHANGED');
      await ports.execute(record.enabledChangeSet);await ports.waitStack();
      check((await ports.audit(false)).result==='PASS','EVENTS_AND_FUNCTIONS_REQUIRED');
      await ports.verifyWeb();await ports.resume(record);
      record.paused=false;record.everLive=true;record.phase='LIVE';record.failure=null;await save();return record;
    }
    throw new Error('UNKNOWN_DEPLOYMENT_PHASE');
  }catch(error){
    record.failure=/^[A-Z0-9_]+$/.test(error.message)?error.message:'OPERATOR_DEPENDENCY_FAILED';
    if(record.paused){try{await ports.keepPaused(record);}catch{record.pauseReconciliationRequired=true;}}
    await save();throw new Error(record.failure);
  }
}
