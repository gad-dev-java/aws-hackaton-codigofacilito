import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {readFile,writeFile,mkdir,rename} from 'node:fs/promises';
import path from 'node:path';
import {randomUUID} from 'node:crypto';
import {check,pause,validateOutputs} from './document-toolkit.mjs';
import {invalidatePendingDocuments} from './drain-documents.mjs';
const execute=promisify(execFile);
const S=value=>({S:value}),N=value=>({N:String(value)});
export async function deploymentPorts(options,record){
  const {artifact,stage,inputsPath,statePath,revision}=options,tools=path.join(stage,'tools'),scripts=path.join(tools,'scripts');
  const inputs=JSON.parse(await readFile(inputsPath,'utf8'));
  check(inputs.Region==='us-east-2' && inputs.AwsProfile==='hackaton-aws-codigo-facilito','AWS_DEPLOYMENT_IDENTITY');
  let outputs;
  const run=async(program,args,timeout=60000)=>{
    try{return await execute(program,args,{windowsHide:true,timeout,maxBuffer:16*1024*1024,
      env:{...process.env,AWS_EC2_METADATA_DISABLED:'true',AWS_MAX_ATTEMPTS:'1',SAM_CLI_TELEMETRY:'0'}});}
    catch{throw new Error('OPERATOR_COMMAND_NOT_CONFIRMED');}
  };
  const aws=async args=>{const result=await run('aws',[...args,'--profile',inputs.AwsProfile,'--region',inputs.Region,'--output','json','--no-cli-pager'],args[0]==='cloudformation' && args[1]==='wait'?1200000:60000);
    return result.stdout.trim()?JSON.parse(result.stdout):{};};
  const script=async(name,args)=>run('pwsh',['-NoProfile','-File',path.join(scripts,name),...args],1200000);
  const json=async name=>JSON.parse(await readFile(path.join(stage,name),'utf8'));
  const save=async data=>{await mkdir(path.dirname(statePath),{recursive:true});const temporary=statePath+'.'+process.pid+'.tmp';
    await writeFile(temporary,JSON.stringify(data,null,2)+String.fromCharCode(10));await rename(temporary,statePath);};
  const refresh=async()=>{
    const result=await aws(['cloudformation','describe-stacks','--stack-name','pasoclaro-demo']);
    outputs=Object.fromEntries(result.Stacks[0].Outputs.map(e=>[e.OutputKey,e.OutputValue]));return outputs;
  };
  const table=()=>outputs?.SessionTableName??record.previous?.outputs?.SessionTableName;
  const lockKey={PK:S('CONTROL#DEPLOY'),SK:S('LOCK')},controlKey={PK:S('CONTROL#DEMO'),SK:S('LIMITS')};
  const getRow=key=>aws(['dynamodb','get-item','--table-name',table(),'--key',JSON.stringify(key),'--consistent-read']);
  const assertLock=async()=>{
    const [{Item:lock},{Item:control}]=await Promise.all([getRow(lockKey),getRow(controlKey)]);
    check(lock?.owner?.S===record.lockOwner && lock.sourceRevision?.S===revision && Number(lock.leaseUntil?.N)>Date.now()/1000
      && control?.enabled?.BOOL===false,'DEPLOYMENT_LOCK_NOT_OWNED');
  };
  return {
    now:Date.now,save,
    verifyArtifact:async()=>{
      const result=await run('python',[path.join(scripts,'verify-release-artifact.py'),'--directory',artifact,'--expected-revision',revision,'--require-feature','002']);
      return JSON.parse(result.stdout);
    },
    current:async()=>{
      await refresh();
      const api=await aws(['lambda','get-function-configuration','--function-name',outputs.ApiFunctionName]);
      const worker=outputs.DocumentFunctionName?await aws(['lambda','get-function-configuration','--function-name',outputs.DocumentFunctionName]):null;
      return {sourceRevision:outputs.PublishedRevision,hasWorker:!!worker,apiHash:api.CodeSha256,workerHash:worker?.CodeSha256??null,
        workerArn:worker?.FunctionArn??null,outputs};
    },
    prepare:async enabled=>{
      await refresh();
      const name='changeset-'+(enabled?'enabled':'disabled')+'-'+randomUUID()+'.json',file=path.join(stage,name);
      await script('prepare-document-change-set.ps1',['-StageDirectory',stage,'-InputsPath',inputsPath,'-SourceRevision',revision,
        '-EnableDocumentEvents',String(enabled),'-OutputPath',file]);
      return (await json(name)).changeSetArn;
    },
    auditChangeSet:async(name,phase)=>{
      const file='audit-changeset-'+randomUUID()+'.json';
      await script('verify-document-infrastructure.ps1',['-InputsPath',inputsPath,'-Mode','ChangeSet','-EventPhase',phase,'-ArtifactDirectory',artifact,
        '-ExpectedRevision',revision,'-ChangeSetName',name,'-OutputPath',path.join(stage,file)]);
      return json(file);
    },
    review:async()=>{
      const review=JSON.parse(await readFile(options.guideReviewPath,'utf8'));
      check(review.sourceRevision===revision && /^[a-f0-9]{64}$/.test(review.objectReference?.sha256??''),'REVIEWED_GUIDE_IDENTITY');
      await refresh();
      check(process.env.JAVA_HOME,'JAVA_HOME21_REQUIRED');
      const executable=path.join(process.env.JAVA_HOME,'bin',process.platform==='win32'?'java.exe':'java');
      const awsBinary=await run('pwsh',['-NoProfile','-Command',"(Get-Command aws -CommandType Application).Source"]);
      const file=path.join(stage,'reviewed-guide-revalidated.json');
      const classpath=[path.join(tools,'classes'),path.join(stage,'worker-runtime'),path.join(stage,'worker-runtime/lib/*')].join(path.delimiter);
      // Explicit profile through the SDK credential process; no exported secrets are read or printed here.
      const java=await execute(executable,['-cp',classpath,'PrepareDemoGuide','--mode','verify','--table',outputs.SessionTableName,
        '--bucket',outputs.PrivateBucketName,'--aws-executable',awsBinary.stdout.trim(),'--expected-guide-sha',review.objectReference.sha256,'--output',file],
        {windowsHide:true,timeout:90000,maxBuffer:1024*1024,env:{...process.env,AWS_PROFILE:inputs.AwsProfile,AWS_REGION:inputs.Region,AWS_EC2_METADATA_DISABLED:'true'}});
      const verified=JSON.parse(await readFile(file,'utf8'));
      check(verified.result==='PASS' && verified.sourceRevision===revision && verified.contextHash===review.contextHash
        && verified.profileSha256===review.profileSha256 && verified.objectReference.sha256===review.objectReference.sha256,'REVIEWED_CACHE_CHANGED');
      return review;
    },
    pause:async()=>{
      await refresh();const currentRevision=outputs.PublishedRevision;
      check([record.previous?.sourceRevision,revision].includes(currentRevision),'ANOTHER_REVISION_DEPLOYED');
      record.lockOwner=randomUUID();await save(record);
      const owner=record.lockOwner,lease=Math.floor(Date.now()/1000)+7200;
      const actions=[{Put:{TableName:table(),Item:{...lockKey,owner:S(owner),sourceRevision:S(revision),leaseUntil:N(lease),expiresAt:N(lease)},
        ConditionExpression:'attribute_not_exists(PK) OR leaseUntil<:now',ExpressionAttributeValues:{':now':N(Math.floor(Date.now()/1000))}}},
        {Update:{TableName:table(),Key:controlKey,UpdateExpression:'SET enabled=:no',ConditionExpression:'enabled=:yes',
          ExpressionAttributeValues:{':yes':{BOOL:true},':no':{BOOL:false}}}}];
      try{await aws(['dynamodb','transact-write-items','--transact-items',JSON.stringify(actions),'--client-request-token',randomUUID()]);}
      catch(error){const {Item:locked}=await getRow(lockKey);if(locked?.owner?.S!==owner)throw error;}
      record.paused=true;record.pausedAt=Date.now();await save(record);await assertLock();
    },
    assertLock,
    disableEvents:async()=>{
      await refresh();const config=await aws(['s3api','get-bucket-notification-configuration','--bucket',outputs.PrivateBucketName]);
      check(!(config.TopicConfigurations?.length || config.QueueConfigurations?.length || config.EventBridgeConfiguration),'UNEXPECTED_BUCKET_NOTIFICATION');
      const expected=outputs.DocumentFunctionName?
        (await aws(['lambda','get-function-configuration','--function-name',outputs.DocumentFunctionName])).FunctionArn:null;
      check((config.LambdaFunctionConfigurations??[]).every(n=>n.LambdaFunctionArn===expected),'UNEXPECTED_LAMBDA_NOTIFICATION');
      if(config.LambdaFunctionConfigurations?.length){
        const file=path.join(stage,'notifications-paused.json');await writeFile(file,'{}');
        await aws(['s3api','put-bucket-notification-configuration','--bucket',outputs.PrivateBucketName,'--notification-configuration','file://'+file]);
      }
    },
    wait:async milliseconds=>{
      const end=Date.now()+milliseconds;while(Date.now()<end)await pause(Math.min(1000,end-Date.now()));
    },
    invalidatePending:async()=>invalidatePendingDocuments(aws,table()),
    execute:async changeSet=>{
      const info=await aws(['cloudformation','describe-change-set','--stack-name','pasoclaro-demo','--change-set-name',changeSet]);
      if(info.ExecutionStatus==='EXECUTE_COMPLETE' || info.ExecutionStatus==='EXECUTE_IN_PROGRESS')return;
      check(info.ExecutionStatus==='AVAILABLE','CHANGESET_NOT_EXECUTABLE');
      await aws(['cloudformation','execute-change-set','--stack-name','pasoclaro-demo','--change-set-name',changeSet,'--client-request-token',randomUUID()]);
    },
    waitStack:async()=>{await aws(['cloudformation','wait','stack-update-complete','--stack-name','pasoclaro-demo']);await refresh();},
    audit:async disabled=>{
      await refresh();const file='audit-deployed-'+randomUUID()+'.json';
      await script('verify-document-infrastructure.ps1',['-InputsPath',inputsPath,'-Mode','Deployed','-ArtifactDirectory',artifact,'-ExpectedRevision',revision,
        '-OutputPath',path.join(stage,file),...(disabled?['-EventsDisabled']:[])]);
      return json(file);
    },
    publishAssets:async()=>{
      await refresh();
      await script('publish-demo-assets.ps1',['-BucketName',outputs.PrivateBucketName,'-AwsProfile',inputs.AwsProfile,'-Region',inputs.Region,
        '-AssetDirectory',path.join(stage,'assets'),'-Format','content-addressed-v1','-OutputPath',path.join(stage,'published-template-versions.json')]);
      await script('init-demo-control.ps1',['-TableName',outputs.SessionTableName,'-AwsProfile',inputs.AwsProfile,'-Region',inputs.Region,'-WorkDirectory',path.join(stage,'control-private'),'-RequireExisting']);
      await assertLock();
    },
    publishWeb:async()=>{
      await refresh();validateOutputs(outputs);
      const outputFile=path.join(stage,'deployment-outputs.json');await writeFile(outputFile,JSON.stringify(outputs));
      const resultFile=path.join(stage,'web-publication.json');
      let previous;try{previous=JSON.parse(await readFile(resultFile,'utf8'));}catch{}
      let complete=false;
      if(previous?.sourceRevision===revision){
        const result=await aws(['amplify','get-job','--app-id',outputs.AmplifyAppId,'--branch-name','main','--job-id',previous.jobId]);
        complete=result.job.summary.status==='SUCCEED';
      }
      if(!complete)await script('publish-document-web.ps1',['-StageDirectory',stage,'-InputsPath',inputsPath,'-OutputsPath',outputFile,'-OutputPath',resultFile]);
      const publication=JSON.parse(await readFile(resultFile,'utf8'));record.web=publication;await save(record);
      const deadline=Date.now()+600000;
      while(Date.now()<deadline){
        const result=await aws(['amplify','get-job','--app-id',outputs.AmplifyAppId,'--branch-name','main','--job-id',publication.jobId]);
        const status=result.job.summary.status;
        if(status==='SUCCEED')return;
        check(!['FAILED','CANCELLED'].includes(status),'WEB_DEPLOYMENT_FAILED');await pause(3000);
      }
      throw new Error('WEB_DEPLOYMENT_DEADLINE');
    },
    verifyWeb:async()=>{
      await refresh();validateOutputs(outputs);
      let matches=false;
      for(let i=0;i<10;i++){
        const response=await fetch(outputs.FrontendUrl+'/assets/source-revision.txt',{redirect:'error',signal:AbortSignal.timeout(15000),cache:'no-store'});
        if(response.ok && (await response.text()).trim()===revision){matches=true;break;}await pause(2000);
      }
      check(matches,'PUBLIC_WEB_REVISION');
      const health=await fetch(outputs.ApiBaseUrl.replace(/\/api\/v1$/,'/actuator/health'),{redirect:'error',signal:AbortSignal.timeout(15000)});
      check(health.status===200,'PUBLIC_API_HEALTH');
      const destination=path.join(path.dirname(statePath),'deployment-outputs.json');await writeFile(destination,JSON.stringify(outputs,null,2)+String.fromCharCode(10));
    },
    resume:async()=>{
      await assertLock();
      const actions=[{Delete:{TableName:table(),Key:lockKey,ConditionExpression:'#owner=:owner AND sourceRevision=:revision',
        ExpressionAttributeNames:{'#owner':'owner'},ExpressionAttributeValues:{':owner':S(record.lockOwner),':revision':S(revision)}}},
        {Update:{TableName:table(),Key:controlKey,UpdateExpression:'SET enabled=:yes',ConditionExpression:'enabled=:no',
          ExpressionAttributeValues:{':yes':{BOOL:true},':no':{BOOL:false}}}}];
      try{await aws(['dynamodb','transact-write-items','--transact-items',JSON.stringify(actions),'--client-request-token',randomUUID()]);}
      catch(error){
        const [{Item:lock},{Item:control}]=await Promise.all([getRow(lockKey),getRow(controlKey)]);await refresh();
        if(lock || control?.enabled?.BOOL!==true || outputs.PublishedRevision!==revision)throw error;
      }
    },
    keepPaused:async()=>{await assertLock();},
  };
}
