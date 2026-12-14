import {check} from './document-toolkit.mjs';
import {randomUUID} from 'node:crypto';
const s=value=>({S:value}),n=value=>({N:String(value)}),nil=()=>({NULL:true});
/** Partial updates only. Never rewrites answers, revision, expiry, usage, exports or generic cache. */
export async function invalidatePendingDocuments(aws,table,{now=Date.now}={}){
  const report={invalidated:0,liveLeases:0,skipped:0};let last;
  const control=()=>aws(['dynamodb','get-item','--table-name',table,'--key',JSON.stringify({PK:s('CONTROL#DEMO'),SK:s('LIMITS')}),'--consistent-read']);
  do{
    check((await control()).Item?.enabled?.BOOL===false,'DRAIN_REQUIRES_PAUSE');
    const page=await aws(['dynamodb','scan','--table-name',table,'--consistent-read','--no-paginate','--limit','25',
      '--filter-expression','begins_with(SK,:doc) AND #status IN (:awaiting,:queued,:analyzing,:guide)',
      '--expression-attribute-names',JSON.stringify({'#status':'status'}),'--expression-attribute-values',JSON.stringify({
        ':doc':s('DOC#'),':awaiting':s('AWAITING_UPLOAD'),':queued':s('QUEUED'),':analyzing':s('ANALYZING'),':guide':s('PREPARING_GUIDE')}),
      ...(last?['--exclusive-start-key',JSON.stringify(last)]:[])]);
    for(const doc of page.Items??[]){
      if(doc.leaseUntil?.S && Date.parse(doc.leaseUntil.S)>now()){report.liveLeases++;continue;}
      const sessionKey={PK:doc.PK,SK:s('META')};
      const {Item:meta}=await aws(['dynamodb','get-item','--table-name',table,'--key',JSON.stringify(sessionKey),'--consistent-read',
        '--projection-expression','PK,SK,accessState,expiresAt,inputMode,activeDocument,stateVersion,updatedAt']);
      if(!meta || meta.accessState?.S!=='ACTIVE' || Number(meta.expiresAt.N)*1000<=now()){report.skipped++;continue;}
      const retryable=!!(doc.original?.M?.versionId?.S || doc.retainedSource?.M?.versionId?.S);
      const problem={M:{code:s('ANALYSIS_FAILED'),message:s('La publicación interrumpió la preparación. Tus respuestas se conservan.'),
        retryable:{BOOL:retryable},actions:{L:(retryable?['RETRY_ANALYSIS','CHOOSE_FILE','USE_EXAMPLE']:['CHOOSE_FILE','USE_EXAMPLE']).map(s)}}};
      const updated=s(new Date(Math.max(now(),Date.parse(meta.updatedAt.S)+1,Date.parse(doc.updatedAt.S)+1)).toISOString());
      const docValues={':old':doc.updatedAt,':state':doc.status,':failed':s('FAILED'),':problem':problem,':updated':updated,':none':nil()};
      const actions=[{Update:{TableName:table,Key:{PK:doc.PK,SK:doc.SK},
        UpdateExpression:'SET #status=:failed, problem=:problem, updatedAt=:updated, leaseOwner=:none, leaseUntil=:none',
        ConditionExpression:'updatedAt=:old AND #status=:state',ExpressionAttributeNames:{'#status':'status'},ExpressionAttributeValues:docValues}}];
      if(meta.inputMode?.S==='UPLOAD' && meta.activeDocument?.M?.documentId?.S===doc.documentId?.S){
        const legacy=!meta.stateVersion,values={':id':doc.documentId,':active':s('ACTIVE'),':now':n(Math.floor(now()/1000)),
          ':next':n(Number(meta.stateVersion?.N??0)+1),':failed':s('FAILED'),':problem':problem,':updated':updated,
          ':step':s('PREPARATION'),':none':nil(),':guide':{M:{status:s('FAILED'),origin:nil(),objectKey:nil(),versionId:nil(),sha256:nil(),documentId:doc.documentId}}};
        if(!legacy)values[':old']=meta.stateVersion;
        actions.push({Update:{TableName:table,Key:sessionKey,UpdateExpression:'SET activeDocument.#status=:failed, activeDocument.problem=:problem, activeDocument.updatedAt=:updated, guide=:guide, stateVersion=:next, updatedAt=:updated, currentStep=:step, currentFieldId=:none',
          ConditionExpression:'accessState=:active AND expiresAt>:now AND activeDocument.documentId=:id AND '+(legacy?'attribute_not_exists(stateVersion)':'stateVersion=:old'),
          ExpressionAttributeNames:{'#status':'status'},ExpressionAttributeValues:values}});
      }
      try{
        await aws(['dynamodb','transact-write-items','--transact-items',JSON.stringify(actions),'--client-request-token',randomUUID()]);
        report.invalidated++;
      }catch{throw new Error('DRAIN_CAS_NOT_CONFIRMED');}
    }
    last=page.LastEvaluatedKey;
  }while(last && Object.keys(last).length);
  return report;
}
