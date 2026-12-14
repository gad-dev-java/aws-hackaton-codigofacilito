import {randomUUID} from 'node:crypto';
import {readFile,writeFile} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {check,pause,fixture,makeTransport,create,authorize,waitDocument,writtenJourney,verifyToolProvenance} from './document-toolkit.mjs';
export async function runDocumentSecurity(transport,file,{wait=pause,now=Date.now}={}){
  const sessions=[],checks={},revokedSessions=[];let lastRevoked=0;
  const report={result:'FAIL',checks,revokedSessions};
  const open=async()=>{const access=await create(transport);sessions.push(access);return access;};
  const revoke=async access=>{
    check((await transport.call('DELETE','/sessions/'+access.id,{access})).status===204,'REVOKE_HTTP');
    if(!access.revoked){access.revoked=true;lastRevoked=now();revokedSessions.push({sessionId:access.id,expiresAt:access.snapshot.expiresAt,revokedAtObserved:new Date(lastRevoked).toISOString()});}
  };
  try{
    const owner=await open(),other=await open(),requestKey=randomUUID();
    for(const suffix of ['', '/upload','/analysis/retry','/example']){
      const method=suffix?'POST':'GET',body=suffix==='/upload'?{fileName:file.fileName,contentType:file.contentType,fileSizeBytes:file.bytes.length,expectedDocumentId:null}:
        suffix?{expectedDocumentId:null}:undefined;
      const crossed=await transport.call(method,'/sessions/'+owner.id+suffix,{access:other,body,key:requestKey});
      check(crossed.status===404,'CROSS_SESSION_ACCESS');check(!crossed.body?.answers,'CROSS_SESSION_PAYLOAD');
    }
    checks.crossSessionAccess=true;
    const grant=await authorize(transport,owner,file);check(grant.status===201,'AUTHORIZE_HTTP');
    const badKey=await transport.upload(grant.body,file,{fields:{...grant.body.upload.fields,key:'uploads/'+other.id+'/'+grant.body.documentId+'/original.pdf'}});
    check(badKey.status===403,'POLICY_KEY_BOUNDARY');
    const badSize=await transport.upload(grant.body,file,{bytes:Buffer.concat([file.bytes,Buffer.from('x')])});
    check(badSize.status===403,'POLICY_EXACT_SIZE');
    const badType=await transport.upload(grant.body,file,{fields:{...grant.body.upload.fields,'Content-Type':'image/png'}});
    check(badType.status===403,'POLICY_EXACT_TYPE');checks.signedPolicyBoundaries=true;
    await revoke(owner);
    const late=await transport.upload(grant.body,file);check(late.status===204,'LATE_AUTHORIZED_UPLOAD');
    const gone=await transport.call('GET','/sessions/'+owner.id,{access:owner});
    check(gone.status===410 && !gone.body?.answers,'REVOKED_READ');checks.revocationBeforeUpload=true;
    const replay=await transport.call('POST','/sessions/'+owner.id+'/upload',{access:owner,key:requestKey,
      body:{fileName:file.fileName,contentType:file.contentType,fileSizeBytes:file.bytes.length,expectedDocumentId:null}});
    check(replay.status===410,'REVOKED_REPLAY');checks.revokedMutationBlocked=true;
    const readyOwner=await open(),readyGrant=await authorize(transport,readyOwner,file);
    check(readyGrant.status===201,'READY_AUTHORIZE');check((await transport.upload(readyGrant.body,file)).status===204,'READY_UPLOAD');
    const ready=await waitDocument(transport,readyOwner,{wait});
    check(ready.snapshot.source.document.status==='READY','READY_REQUIRED');
    const written=await writtenJourney(transport,readyOwner,ready.snapshot);
    const content='/sessions/'+readyOwner.id+'/exports/'+written.exportId+'/content';
    check((await transport.call('GET',content,{access:other})).status===404,'CROSS_EXPORT');
    await revoke(readyOwner);check((await transport.call('GET',content,{access:readyOwner})).status===410,'REVOKED_EXPORT');
    checks.readyAndPdfRevocation=true;
    const active=await open(),activeGrant=await authorize(transport,active,file);
    check(activeGrant.status===201 && (await transport.upload(activeGrant.body,file)).status===204,'ACTIVE_UPLOAD');
    let observed=false;
    for(let i=0;i<25;i++){
      const state=await transport.call('GET','/sessions/'+active.id,{access:active});
      check(state.status===200,'ACTIVE_POLL');
      if(['ANALYZING','PREPARING_GUIDE'].includes(state.body.source.document.status)){observed=true;break;}
      if(['READY','FAILED','REJECTED'].includes(state.body.source.document.status))break;
      await wait(350);
    }
    await revoke(active);checks.revocationDuringAnalysis=observed;
    await revoke(other);
    const left=Math.max(0,lastRevoked+111000-now());await wait(left);
    for(const access of sessions){
      check((await transport.call('DELETE','/sessions/'+access.id,{access})).status===204,'REPEATED_REVOKE');
      check((await transport.call('GET','/sessions/'+access.id,{access})).status===410,'REVOKED_AFTER_SETTLE');
    }
    const expired=await transport.upload(grant.body,file,{allowExpired:true});
    check(expired.status===403,'EXPIRED_POLICY');checks.expiredSignatureRejected=true;
    // Physical marker/version inspection is performed by the operator PowerShell wrapper.
    report.result=Object.values(checks).every(Boolean)?'HTTP_PASS_PENDING_STORAGE_AUDIT':'BLOCKED_STAGE_NOT_OBSERVED';
  }catch(error){report.failure=/^[A-Z0-9_]+$/.test(error.message)?error.message:'TRANSPORT_OR_VALIDATION_FAILED';}
  finally{
    for(const access of sessions)if(!access.revoked)try{await revoke(access);}catch{report.cleanupFailure=true;}
  }
  return report;
}
async function main(){
  const args=process.argv.slice(2);check(args.length===4 && args[0]==='--outputs' && args[2]==='--output','ARGUMENTS');
  const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..'),outputs=JSON.parse(await readFile(args[1],'utf8'));
  await verifyToolProvenance(root,outputs);
  const manifest=JSON.parse(await readFile(path.join(root,'tests/fixtures/documents/manifest.json'),'utf8'));
  const report=await runDocumentSecurity(makeTransport(outputs),await fixture(root,manifest.documents.find(d=>d.id==='P01')));
  Object.assign(report,{sourceRevision:outputs.PublishedRevision,provenance:'AWS_OWN_FICTIONAL_SESSIONS',region:'us-east-2'});
  await writeFile(args[3],JSON.stringify(report,null,2)+'\n');console.log(report.result);
  if(report.result!=='HTTP_PASS_PENDING_STORAGE_AUDIT')process.exitCode=1;
}
if(process.argv[1] && import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)main().catch(()=>{console.error('BLOCKED: auditoría no confirmada');process.exitCode=1;});
