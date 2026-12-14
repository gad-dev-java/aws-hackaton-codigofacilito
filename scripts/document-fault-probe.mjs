import {check,sha,waitDocument} from './document-toolkit.mjs';
import {randomUUID} from 'node:crypto';
const s=value=>({S:value}),n=value=>({N:String(value)}),nil=()=>({NULL:true});
/** Only the caller's own fictional READY session; CAS preserves all answers, TTL and counters. */
export async function injectOwnedFailure(aws,outputs,access,snapshot){
  const docId=snapshot.source.document?.documentId;
  check(snapshot.source.mode==='UPLOAD' && snapshot.source.document?.status==='READY' && docId,'FAULT_REQUIRES_OWN_READY_DOCUMENT');
  const key=sort=>({PK:s('SESSION#'+access.id),SK:s(sort)});
  const get=sort=>aws(['dynamodb','get-item','--table-name',outputs.SessionTableName,'--key',JSON.stringify(key(sort)),'--consistent-read']);
  const [{Item:meta},{Item:doc}]=await Promise.all([get('META'),get('DOC#'+docId)]);
  const tokenHash=sha(Buffer.from(access.token,'base64url'));
  check(meta?.tokenHash?.S===tokenHash && meta.accessState.S==='ACTIVE' && meta.activeDocument.M.documentId.S===docId
    && doc?.status?.S==='READY' && doc.original?.M?.versionId?.S && Number(meta.expiresAt.N)>Date.now()/1000,'FAULT_OWNERSHIP_OR_STATE');
  const beforeVersion=meta.stateVersion.N,beforeUpdated=doc.updatedAt.S;
  const now=new Date(Math.max(Date.now(),Date.parse(meta.updatedAt.S)+1,Date.parse(doc.updatedAt.S)+1)).toISOString();
  const problem={M:{code:s('ANALYSIS_FAILED'),message:s('Fallo controlado en una sesión ficticia de verificación.'),retryable:{BOOL:true},
    actions:{L:['RETRY_ANALYSIS','CHOOSE_FILE','USE_EXAMPLE'].map(s)}}};
  const failedDoc=structuredClone(doc);failedDoc.status=s('FAILED');failedDoc.problem=problem;failedDoc.updatedAt=s(now);
  const failedMeta=structuredClone(meta);failedMeta.stateVersion=n(Number(beforeVersion)+1);failedMeta.updatedAt=s(now);
  failedMeta.currentStep=s('PREPARATION');failedMeta.currentFieldId=nil();
  failedMeta.activeDocument.M.status=s('FAILED');failedMeta.activeDocument.M.problem=problem;failedMeta.activeDocument.M.updatedAt=s(now);
  failedMeta.guide={M:{status:s('FAILED'),origin:nil(),objectKey:nil(),versionId:nil(),sha256:nil(),documentId:s(docId),contextHash:nil()}};
  const actions=[{Put:{TableName:outputs.SessionTableName,Item:failedMeta,
    ConditionExpression:'stateVersion=:version AND tokenHash=:hash AND accessState=:active AND expiresAt>:now',
    ExpressionAttributeValues:{':version':n(beforeVersion),':hash':s(tokenHash),':active':s('ACTIVE'),':now':n(Math.floor(Date.now()/1000))}}},
    {Put:{TableName:outputs.SessionTableName,Item:failedDoc,ConditionExpression:'updatedAt=:old AND #status=:ready',
      ExpressionAttributeNames:{'#status':'status'},ExpressionAttributeValues:{':old':s(beforeUpdated),':ready':s('READY')}}}];
  await aws(['dynamodb','transact-write-items','--transact-items',JSON.stringify(actions),'--client-request-token',randomUUID()]);
  return {documentId:docId,revision:Number(meta.revision.N),expiresAt:Number(meta.expiresAt.N),usage:structuredClone(meta.usage)};
}
export async function verifyOwnedRetry(transport,aws,outputs,access,{wait,now}={}){
  const path='/sessions/'+access.id;
  const before=await transport.call('GET',path,{access});check(before.status===200,'FAULT_READ_BEFORE');
  await injectOwnedFailure(aws,outputs,access,before.body);
  const failed=await transport.call('GET',path,{access});check(failed.status===200 && failed.body.source.document.status==='FAILED','FAULT_NOT_OBSERVED');
  const body={expectedDocumentId:failed.body.source.document.documentId},key=randomUUID();
  const first=await transport.call('POST',path+'/analysis/retry',{access,body,key});check(first.status===202,'RETRY_COPY_HTTP');
  const replay=await transport.call('POST',path+'/analysis/retry',{access,body,key});
  check(replay.status===202 && replay.replayed && JSON.stringify(replay.body)===JSON.stringify(first.body),'RETRY_COPY_REPLAY');
  const ready=await waitDocument(transport,access,{...(wait?{wait}:{}),...(now?{now}: {})});
  check(ready.snapshot.source.document.status==='READY' && ready.snapshot.source.document.documentId!==body.expectedDocumentId,'RETRY_NEW_DOCUMENT');
  check(ready.snapshot.revision===before.body.revision && JSON.stringify(ready.snapshot.answers)===JSON.stringify(before.body.answers)
    && ready.snapshot.expiresAt===before.body.expiresAt,'RETRY_PROGRESS_CHANGED');
  const oldRetry=await transport.call('POST',path+'/example',{access,body:{expectedDocumentId:ready.snapshot.source.document.documentId},key:randomUUID()});
  check(oldRetry.status===200 && oldRetry.body.source.mode==='EXAMPLE' && oldRetry.body.revision===before.body.revision,'EXAMPLE_AFTER_RETRY');
  return {provenance:'CONTROLLED_OWN_ROW_FAILURE_REAL_AWS_COPY_PIPELINE',retryDocumentId:ready.snapshot.source.document.documentId,result:'PASS'};
}
