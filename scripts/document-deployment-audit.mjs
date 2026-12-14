import {readFile,writeFile} from 'node:fs/promises';
import path from 'node:path';
import {pathToFileURL} from 'node:url';
export function auditDocumentDeployment(o){
  const checks={},outputs=o.outputs??{},bucket=outputs.PrivateBucketName,tableArn=o.table?.Table?.TableArn;
  const arn=o.worker?.FunctionArn,apiArn=o.api?.FunctionArn;
  const all=value=>Array.isArray(value)?value:[value];
  const statements=policy=>all(policy?.Statement??[]).filter(s=>s.Effect==='Allow');
  const includes=(policy,action)=>statements(policy).some(s=>all(s.Action).includes(action));
  const every=Object.values;
  checks.region=o.region==='us-east-2';
  checks.existingBucket=o.physicalBucket===bucket && !!bucket;
  if(o.mode==='ChangeSet'){
    const changes=o.changeSet?.Changes??[],params=o.changeSet?.Parameters??[];
    checks.changeSetReady=o.changeSet?.Status==='CREATE_COMPLETE' && o.changeSet?.ExecutionStatus==='AVAILABLE';
    checks.noStatefulReplacement=changes.every(c=>!['PrivateBucket','SessionTable'].includes(c.ResourceChange?.LogicalResourceId)
      || c.ResourceChange.Action!=='Remove' && c.ResourceChange.Replacement==='False');
    checks.exactBucketParameter=params.some(p=>p.ParameterKey==='ExistingPrivateBucketName' && p.ParameterValue===bucket);
    checks.exactRevision=params.some(p=>p.ParameterKey==='SourceRevision' && p.ParameterValue===o.expectedRevision);
    checks.sharedConcurrency=params.some(p=>p.ParameterKey==='UseReservedConcurrency' && p.ParameterValue==='false');
    checks.eventsParameter=params.some(p=>p.ParameterKey==='EnableDocumentEvents' && p.ParameterValue===(o.eventPhase==='EnableOnly'?'true':'false'));
    if(o.eventPhase==='EnableOnly')checks.onlyEnablesNotification=changes.every(c=>c.ResourceChange?.LogicalResourceId==='PrivateBucket'
      && c.ResourceChange.Action==='Modify' && c.ResourceChange.Replacement==='False');
    checks.reviewedArtifact=o.artifactVerified===true && /^[a-f0-9]{40}$/.test(o.expectedRevision??'');
    return {result:every(checks).every(Boolean)?'CHANGESET_PASS':'FAIL',checks,sourceRevision:o.expectedRevision,provenance:o.provenance};
  }
  const prefixes=['uploads/','analyses/','exports/'];
  checks.revision=outputs.PublishedRevision===o.expectedRevision;
  checks.publicBlocked=Object.values(o.publicAccess?.PublicAccessBlockConfiguration??{}).length===4
    && Object.values(o.publicAccess.PublicAccessBlockConfiguration).every(v=>v===true);
  checks.versioned=o.versioning?.Status==='Enabled';
  checks.encrypted=o.encryption?.ServerSideEncryptionConfiguration?.Rules?.[0]?.ApplyServerSideEncryptionByDefault?.SSEAlgorithm==='AES256';
  checks.tlsOnly=all(o.bucketPolicy?.Statement??[]).some(s=>s.Effect==='Deny' && s.Condition?.Bool?.['aws:SecureTransport']==='false');
  const life=o.lifecycle?.Rules??[];
  checks.lifecycle=prefixes.every(prefix=>life.some(r=>r.Status==='Enabled' && (r.Prefix??r.Filter?.Prefix)===prefix
    && r.Expiration?.Days===1 && r.NoncurrentVersionExpiration?.NoncurrentDays===1)
    && life.some(r=>r.Status==='Enabled' && (r.Prefix??r.Filter?.Prefix)===prefix && r.Expiration?.ExpiredObjectDeleteMarker===true))
    && life.every(r=>prefixes.includes(r.Prefix??r.Filter?.Prefix));
  const notices=o.notifications?.LambdaFunctionConfigurations??[];
  checks.notification=o.documentEventsExpected===false?notices.length===0:notices.length===1 && notices[0].LambdaFunctionArn===arn
    && JSON.stringify(notices[0].Events)==='["s3:ObjectCreated:*"]'
    && notices[0].Filter?.Key?.FilterRules?.length===1 && notices[0].Filter.Key.FilterRules[0].Name==='prefix'
    && notices[0].Filter.Key.FilterRules[0].Value==='uploads/';
  const grants=all(o.workerPermission?.Statement??[]);
  checks.sourcePermission=grants.length===1 && grants.every(s=>s.Principal?.Service==='s3.amazonaws.com'
    && s.Action==='lambda:InvokeFunction' && s.Condition?.ArnLike?.['AWS:SourceArn']==='arn:aws:s3:::'+bucket
    && s.Condition?.StringEquals?.['AWS:SourceAccount']===o.accountId);
  checks.workerRuntime=o.worker?.Runtime==='java21' && o.worker?.Timeout===90 && o.worker?.MemorySize===1024
    && o.worker?.Handler==='org.springframework.cloud.function.adapter.aws.FunctionInvoker::handleRequest';
  checks.apiRuntime=o.api?.Runtime==='java21' && o.api?.Timeout===25 && o.api?.MemorySize===1024
    && o.api?.Handler==='com.pasoclaro.api.config.StreamLambdaHandler::handleRequest';
  checks.exactEnvironments=[o.api,o.worker].every(f=>f?.Environment?.Variables?.PASOCLARO_RELEASE_SHA===o.expectedRevision
    && f.Environment.Variables.PASOCLARO_TABLE_NAME===outputs.SessionTableName && f.Environment.Variables.PASOCLARO_BUCKET_NAME===bucket)
    && o.worker?.Environment?.Variables?.MAIN_CLASS==='com.pasoclaro.worker.WorkerApplication';
  checks.noVpcSnapStartProvisioning=[o.api,o.worker].every(f=>!f?.VpcConfig?.VpcId && (!f?.SnapStart?.ApplyOn || f.SnapStart.ApplyOn==='None'))
    && [o.apiProvisioned,o.workerProvisioned].every(p=>p && (p.ProvisionedConcurrencyConfigs??[]).length===0);
  checks.logRetention=[o.api,o.worker].every(f=>(o.logGroups?.logGroups??[]).some(g=>g.logGroupName==='/aws/lambda/'+f.FunctionName && g.retentionInDays===7));
  checks.codeHashes=o.worker?.CodeSha256===o.workerExpectedSha256 && o.api?.CodeSha256===o.apiExpectedSha256
    && !!o.workerExpectedSha256 && !!o.apiExpectedSha256;
  checks.noReservations=o.workerConcurrency?.ReservedConcurrentExecutions===undefined && o.apiConcurrency?.ReservedConcurrentExecutions===undefined
    && o.accountQuota?.AccountLimit?.ConcurrentExecutions>=10;
  checks.asyncBounded=o.async?.MaximumRetryAttempts===0 && o.async?.MaximumEventAgeInSeconds===120
    && !Object.values(o.async?.DestinationConfig??{}).some(v=>v?.Destination);
  checks.table=o.table?.Table?.BillingModeSummary?.BillingMode==='PAY_PER_REQUEST' && !(o.table.Table.GlobalSecondaryIndexes??[]).length
    && o.ttl?.TimeToLiveDescription?.TimeToLiveStatus==='ENABLED' && o.ttl.TimeToLiveDescription.AttributeName==='expiresAt';
  checks.noManagedPolicies=(o.workerManaged?.AttachedPolicies??[]).length===0 && (o.apiManaged?.AttachedPolicies??[]).length===0;
  const apiAllowed=new Set(['dynamodb:GetItem','dynamodb:PutItem','dynamodb:UpdateItem','dynamodb:DeleteItem','dynamodb:Query',
    's3:GetObject','s3:GetObjectVersion','s3:PutObject','s3:DeleteObjectVersion','s3:ListBucket','s3:ListBucketVersions','logs:CreateLogStream','logs:PutLogEvents']);
  const workerAllowed=new Set([...apiAllowed,'textract:DetectDocumentText','bedrock:InvokeModel']);
  checks.exactIamActions=statements(o.apiPolicy).every(s=>all(s.Action).every(a=>apiAllowed.has(a)))
    && statements(o.workerPolicy).every(s=>all(s.Action).every(a=>workerAllowed.has(a)));
  checks.requiredDataActions=['dynamodb:GetItem','dynamodb:PutItem','dynamodb:UpdateItem','dynamodb:DeleteItem','dynamodb:Query',
    's3:GetObjectVersion','s3:PutObject','s3:DeleteObjectVersion','s3:ListBucket','s3:ListBucketVersions'].every(a=>includes(o.apiPolicy,a))
    && ['dynamodb:GetItem','dynamodb:PutItem','dynamodb:UpdateItem','dynamodb:DeleteItem','s3:GetObjectVersion','s3:PutObject','s3:DeleteObjectVersion',
      's3:ListBucket','s3:ListBucketVersions'].every(a=>includes(o.workerPolicy,a));
  checks.workerServices=includes(o.workerPolicy,'textract:DetectDocumentText') && includes(o.workerPolicy,'bedrock:InvokeModel')
    && !includes(o.apiPolicy,'bedrock:InvokeModel') && !includes(o.apiPolicy,'textract:DetectDocumentText');
  const bucketArn='arn:aws:s3:::'+bucket;
  function scoped(policy,worker){
    return statements(policy).every(s=>all(s.Resource).every(resource=>{
      const actions=all(s.Action);
      if(actions.every(a=>a.startsWith('dynamodb:')))return resource===tableArn;
      if(actions.every(a=>a.startsWith('logs:')))return resource==='arn:aws:logs:us-east-2:'+o.accountId+':log-group:/aws/lambda/'+(worker?o.worker.FunctionName:o.api.FunctionName)+':*';
      if(actions.every(a=>a==='textract:DetectDocumentText'))return worker && resource==='*';
      if(actions.every(a=>a==='bedrock:InvokeModel'))return worker && resource==='arn:aws:bedrock:us-east-2::foundation-model/amazon.nova-lite-v1:0';
      if(actions.every(a=>a.startsWith('s3:'))){
        if(actions.some(a=>a.startsWith('s3:List'))){
          const permitted=worker?['uploads/*','analyses/*','guides/*']:['uploads/*','analyses/*','exports/*','templates/taller-demo/v1/*'];
          const values=all(s.Condition?.StringLike?.['s3:prefix']??[]);
          return resource===bucketArn && values.length>0 && values.every(p=>permitted.includes(p));
        }
        const permitted=worker?['uploads/*','analyses/*','guides/*']:['uploads/*','analyses/*','exports/*','guides/*','templates/taller-demo/v1/*'];
        if(!permitted.some(p=>resource===bucketArn+'/'+p))return false;
        if(!worker && actions.includes('s3:PutObject'))return ['uploads/*','exports/*'].some(p=>resource===bucketArn+'/'+p);
        if(!worker && actions.includes('s3:DeleteObjectVersion'))return ['uploads/*','analyses/*','exports/*'].some(p=>resource===bucketArn+'/'+p);
        return true;
      }
      return false;
    }));
  }
  checks.scopedIam=scoped(o.apiPolicy,false) && scoped(o.workerPolicy,true);
  const cors=o.cors?.CORSRules??[];
  checks.bucketCors=cors.length===1 && JSON.stringify(cors[0].AllowedMethods)==='["POST"]'
    && JSON.stringify(cors[0].AllowedOrigins)===JSON.stringify([outputs.FrontendUrl]) && JSON.stringify(cors[0].AllowedHeaders)==='["Content-Type"]';
  checks.apiCors=JSON.stringify(o.httpApi?.CorsConfiguration?.AllowOrigins)===JSON.stringify([outputs.FrontendUrl]);
  checks.throttle=o.stage?.DefaultRouteSettings?.ThrottlingRateLimit===5 && o.stage?.DefaultRouteSettings?.ThrottlingBurstLimit===10;
  checks.budget=Number(o.budget?.Budget?.BudgetLimit?.Amount)===10 && o.budget.Budget.BudgetLimit.Unit==='USD'
    && o.budget.Budget.TimeUnit==='MONTHLY' && Object.keys(o.budget.Budget.CostFilters??{}).length===0
    && (o.budgetNotices?.Notifications??[]).map(n=>n.Threshold).sort((a,b)=>a-b).join(',')==='50,80,100';
  const csp=o.amplify?.app?.customHeaders??'';
  checks.csp=typeof outputs.UploadPostUrl==='string' && csp.includes(outputs.UploadPostUrl.replace(/\/$/,'')) && !csp.includes('s3.*') && !csp.includes('*.s3')
    && csp.includes("frame-ancestors 'none'");
  return {result:every(checks).every(Boolean)?o.documentEventsExpected===false?'STAGED_PASS':'PASS':'FAIL',checks,sourceRevision:o.expectedRevision,provenance:o.provenance};
}
async function main(){
  if(process.argv.length!==4)throw new Error('ARGUMENTS');
  const result=auditDocumentDeployment(JSON.parse(await readFile(process.argv[2],'utf8')));
  await writeFile(process.argv[3],JSON.stringify(result,null,2)+'\n');
  console.log(result.result);if(!['PASS','STAGED_PASS','CHANGESET_PASS'].includes(result.result))process.exitCode=1;
}
if(process.argv[1] && import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)main().catch(()=>{console.error('BLOCKED: infrastructure audit');process.exitCode=1;});
