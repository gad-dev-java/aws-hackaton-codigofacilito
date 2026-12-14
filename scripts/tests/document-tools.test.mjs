import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFile,mkdtemp,writeFile,rm} from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import {randomUUID} from 'node:crypto';
import {injectOwnedFailure} from '../document-fault-probe.mjs';
import {auditDocumentDeployment} from '../document-deployment-audit.mjs';
import {runCase,makeTransport,validateOutputs,fixture,sha} from '../document-toolkit.mjs';
import {runSmoke} from '../smoke-documents.mjs';
import {runDocumentPerformance,correlateWorkerLogs} from '../performance-documents.mjs';
import {runDocumentSecurity} from '../document-security.mjs';
const initial=JSON.parse(await readFile(new URL('../../contracts/examples/session-initial.json',import.meta.url)));
const file={id:'P01',expected:'READY',fileName:'demo.pdf',bytes:Buffer.from('%PDF-fixture'),contentType:'application/pdf',sha256:'fixture'};
function controlled(){
  let now=0,authorizations=0,posts=0;const rows=new Map();
  const result=(status,body)=>({status,body,headers:new Headers(),milliseconds:10,bytes:new Uint8Array()});
  const transport={
    async call(method,route,{access,body}={}){
      if(route==='/sessions'){
        const id=randomUUID(),token='TEST_SECRET_'+randomUUID(),snapshot=structuredClone(initial);
        snapshot.sessionId=id;snapshot.source={mode:'UPLOAD',document:null};
        rows.set(id,{token,snapshot,reads:0,revoked:false});return result(201,{session:snapshot,accessToken:token});
      }
      const parts=route.split('/'),row=rows.get(parts[2]);if(!row || row.token!==access?.token)return result(404,{code:'SESSION_NOT_FOUND'});
      if(method==='DELETE'){row.revoked=true;return result(204);}
      if(row.revoked)return result(410,{code:'SESSION_REVOKED'});
      if(method==='POST' && parts[3]==='upload'){
        if(body.contentType==='application/zip' || body.fileSizeBytes>5242880)return result(422,{code:'VALIDATION_ERROR'});
        authorizations++;const documentId=randomUUID();row.reads=0;
        row.snapshot.source.document={documentId,status:'AWAITING_UPLOAD',problem:null};
        return result(201,{documentId,session:row.snapshot,upload:{method:'POST',url:'https://private-test.s3.us-east-2.amazonaws.com/',
          fields:{key:'uploads/'+parts[2]+'/'+documentId+'/original.pdf','Content-Type':body.contentType,policy:'PRIVATE_TEST_POLICY'},
          expiresAt:new Date(Date.now()+60000).toISOString(),fileSizeBytes:body.fileSizeBytes}});
      }
      if(method==='GET' && parts.length===3){
        const snapshot=structuredClone(row.snapshot),doc=snapshot.source.document;
        if(doc && row.posted){
          doc.status=++row.reads===1?'ANALYZING':row.expected??'READY';
          if(doc.status==='REJECTED')doc.problem={code:row.problemCode??'UNREADABLE_DOCUMENT'};
          if(doc.status==='READY')snapshot.guide={status:'READY',origin:'GENERATED',documentId:doc.documentId,
            items:initial.guide.items.map(item=>({...item,source:{...item.source,documentId:doc.documentId}}))};
        }
        return result(200,snapshot);
      }
      if(method==='PATCH'){
        row.snapshot.revision++;row.exportId=null;const field=parts[4];
        row.snapshot.answers[field]={fieldId:field,value:body.value,confirmed:true};return result(200,structuredClone(row.snapshot));
      }
      if(method==='POST' && parts[3]==='export'){
        const exportId=randomUUID();row.exportId=exportId;return result(200,{exportId,downloadPath:'/sessions/'+parts[2]+'/exports/'+exportId+'/content'});
      }
      if(method==='GET' && parts[3]==='exports')return row.exportId!==parts[4]?result(409,{code:'EXPORT_OUTDATED'}):{...result(200),bytes:Buffer.from('%PDF-controlled')};
      throw new Error('UNEXPECTED_TEST_ROUTE');
    },
    async upload(grant,input,options={}){
      const id=grant.upload.fields.key.split('/')[1],row=rows.get(id);
      if(options.fields?.key && options.fields.key!==grant.upload.fields.key || options.bytes || options.fields?.['Content-Type']==='image/png' || options.allowExpired)return {status:403,acceptedAt:now};
      posts++;row.posted=true;row.expected=input.expected;row.problemCode=input.problemCode;return {status:204,acceptedAt:now};
    }
  };
  return {transport,wait:async ms=>{now+=ms;},now:()=>now,get authorizations(){return authorizations;},get posts(){return posts;},rows};
}
test('one case confirms current sources, written answers and PDF, then revokes without exposing credentials',async()=>{
  const c=controlled(),report=await runCase(c.transport,file,{journey:true,wait:c.wait,now:c.now});
  assert.equal(report.result,'PASS');assert.equal(report.revoked,true);assert.equal(report.writtenRevision,7);
  assert.equal(c.authorizations,1);assert.equal(c.posts,1);
  assert.doesNotMatch(JSON.stringify(report),/TEST_SECRET|PRIVATE_TEST_POLICY|Ana Prueba/);
});
test('request rejection still executes cleanup and returns its observed revocation',async()=>{
  const c=controlled(),report=await runCase(c.transport,{...file,id:'N01',expected:'REQUEST_REJECTED',contentType:'application/zip'},{wait:c.wait,now:c.now});
  assert.equal(report.result,'PASS');assert.equal(report.revoked,true);assert.equal(c.posts,0);
});
test('wrong rejection code and lost transport fail without leaking payloads or retrying mutation',async()=>{
  const c=controlled(),original=c.transport.call;
  c.transport.call=async(m,r,o)=>{const result=await original(m,r,o);if(result.body?.source?.document?.problem)result.body.source.document.problem.code='ENCRYPTED_PDF';return result;};
  const report=await runCase(c.transport,{...file,expected:'REJECTED',problemCode:'MULTIPLE_PAGES'},
    {wait:c.wait,now:c.now});
  assert.equal(report.result,'FAIL');assert.equal(report.failure,'UNEXPECTED_DOCUMENT_PROBLEM');
  const broken=controlled(),call=broken.transport.call;
  broken.transport.call=async(m,r,o)=>{if(r.endsWith('/upload'))throw new Error('SECRET TOKEN PRIVATE_TEST_POLICY');return call(m,r,o);};
  const failed=await runCase(broken.transport,file,{wait:broken.wait,now:broken.now});
  assert.equal(failed.result,'FAIL');assert.equal(failed.revoked,true);assert.equal(failed.failure,'TRANSPORT_OR_VALIDATION_FAILED');
  assert.doesNotMatch(JSON.stringify(failed),/SECRET|POLICY/);
});
test('benchmark requires at least20 bounded samples and computes measured p95',async()=>{
  const c=controlled(),report=await runDocumentPerformance(c.transport,file,{samples:20,wait:c.wait,now:c.now});
  assert.equal(report.result,'PASS');assert.equal(report.sampleCount,20);assert.equal(report.latency.count,20);
  assert.equal(report.latency.p95Milliseconds,2000);assert.equal(c.authorizations,20);assert.equal(report.sessionsCreated,7);
  await assert.rejects(()=>runDocumentPerformance(c.transport,file,{samples:19}),/SAMPLE_BOUNDS/);
  await assert.rejects(()=>runDocumentPerformance(c.transport,file,{samples:31}),/SAMPLE_BOUNDS/);
});
test('complete16-case runner records individual observed results, including request rejects',async()=>{
  const c=controlled(),files=Array.from({length:16},(_,i)=>({...file,id:'C'+i}));
  files[0]={...file,id:'N01',contentType:'application/zip',expected:'REQUEST_REJECTED'};
  const report=await runSmoke(c.transport,files,{wait:c.wait,now:c.now});
  assert.equal(report.result,'PASS');assert.equal(report.cases.length,16);assert.equal(c.authorizations,15);
});
test('security checks policy, cross-session access and revocation with a controlled clock',async()=>{
  const c=controlled(),report=await runDocumentSecurity(c.transport,file,{wait:c.wait,now:c.now});
  assert.equal(report.result,'HTTP_PASS_PENDING_STORAGE_AUDIT');assert.equal(report.checks.revocationDuringAnalysis,true);
  assert.equal(report.revokedSessions.length,4);assert.ok(c.now()>=111000);
  assert.doesNotMatch(JSON.stringify(report),/TEST_SECRET|PRIVATE_TEST_POLICY/);
});
test('AWS outputs must match the exact regional endpoints before credentials can be sent',()=>{
  const outputs={ApiBaseUrl:'https://abc123.execute-api.us-east-2.amazonaws.com/api/v1',PrivateBucketName:'private-test',
    UploadPostUrl:'https://private-test.s3.us-east-2.amazonaws.com/',PublishedRevision:'a'.repeat(40)};
  assert.equal(validateOutputs(outputs),outputs);
  for(const altered of [{...outputs,ApiBaseUrl:outputs.ApiBaseUrl.replace('us-east-2','us-east-1')},
    {...outputs,UploadPostUrl:'https://attacker.invalid/'},{...outputs,PublishedRevision:'dirty'}]){
    assert.throws(()=>validateOutputs(altered));
  }
});
test('multipart sends no Bearer, credentials or redirects and keeps file last',async()=>{
  const outputs={ApiBaseUrl:'https://abc123.execute-api.us-east-2.amazonaws.com/api/v1',PrivateBucketName:'private-test',
    UploadPostUrl:'https://private-test.s3.us-east-2.amazonaws.com/',PublishedRevision:'a'.repeat(40)};
  let seen;const transport=makeTransport(outputs,async(url,options)=>{seen={url,options};return new Response(null,{status:204});});
  await transport.upload({upload:{url:outputs.UploadPostUrl,method:'POST',fileSizeBytes:file.bytes.length,
    expiresAt:new Date(Date.now()+60000).toISOString(),fields:{key:'test',policy:'PRIVATE_TEST_POLICY'}}},file);
  assert.equal(seen.options.headers,undefined);assert.equal(seen.options.credentials,'omit');assert.equal(seen.options.redirect,'error');
  assert.equal([...seen.options.body.keys()].at(-1),'file');
});
test('log correlation distinguishes observed cold/warm/cachehit and missing evidence',()=>{
  const id=randomUUID(),request=randomUUID();
  const events=[{timestamp:1,logStreamName:'s',message:'START RequestId: '+request},
    {timestamp:2,logStreamName:'s',message:'document_job_finished documentId='+id+' status=READY cacheHit=true'},
    {timestamp:3,logStreamName:'s',message:'REPORT RequestId: '+request+' Duration: 100.25 ms Init Duration: 200.50 ms'}];
  const result=correlateWorkerLogs(events,[{documentId:id}]);
  assert.equal(result.complete,true);assert.equal(result.coldCount,1);assert.equal(result.cacheHitCount,1);
  assert.equal(correlateWorkerLogs([], [{documentId:id}]).complete,false);
});
test('fixture bytes must match the reviewed manifest before being uploaded',async()=>{
  const root=await mkdtemp(path.join(os.tmpdir(),'document-fixture-'));
  try{
    const bytes=Buffer.from('test');await writeFile(path.join(root,'demo.pdf'),bytes);
    const data=await fixture(root,{path:'demo.pdf',sha256:sha(bytes)});assert.equal(data.contentType,'application/pdf');
    await assert.rejects(()=>fixture(root,{path:'demo.pdf',sha256:'a'.repeat(64)}),/FIXTURE_CHECKSUM/);
  }finally{await rm(root,{recursive:true,force:true});}
});


test('owned fault injection requires token proof and uses CAS while preserving answers, TTL and usage',async()=>{
  const id=randomUUID(),docId=randomUUID(),token=Buffer.alloc(32,7).toString('base64url');
  const meta={PK:{S:'SESSION#'+id},SK:{S:'META'},tokenHash:{S:sha(Buffer.from(token,'base64url'))},accessState:{S:'ACTIVE'},
    expiresAt:{N:String(Math.floor(Date.now()/1000)+86000)},stateVersion:{N:'12'},revision:{N:'6'},updatedAt:{S:new Date().toISOString()},
    answers:{M:{nombreCompleto:{M:{value:{S:'Prueba Demo'}}}}},usage:{M:{documentAttempts:{N:'1'}}},activeDocument:{M:{documentId:{S:docId}}}};
  const doc={PK:{S:'SESSION#'+id},SK:{S:'DOC#'+docId},status:{S:'READY'},original:{M:{versionId:{S:'real-version'}}},updatedAt:meta.updatedAt};
  const snapshot={source:{mode:'UPLOAD',document:{documentId:docId,status:'READY'}}};
  let written;
  const aws=async args=>{
    if(args.includes('get-item'))return {Item:JSON.parse(args[args.indexOf('--key')+1]).SK.S==='META'?meta:doc};
    written=JSON.parse(args[args.indexOf('--transact-items')+1]);return {};
  };
  await injectOwnedFailure(aws,{SessionTableName:'test-table'},{id,token},snapshot);
  assert.equal(written.length,2);assert.deepEqual(written[0].Put.Item.answers,meta.answers);
  assert.deepEqual(written[0].Put.Item.usage,meta.usage);assert.deepEqual(written[0].Put.Item.expiresAt,meta.expiresAt);
  assert.match(written[0].Put.ConditionExpression,/stateVersion=:version/);assert.match(written[1].Put.ConditionExpression,/updatedAt=:old/);
  assert.equal(written[0].Put.Item.guide.M.versionId.NULL,true);
  written=null;await assert.rejects(()=>injectOwnedFailure(aws,{SessionTableName:'test-table'},{id,token:'other'},snapshot),/FAULT_OWNERSHIP/);
  assert.equal(written,null);
});
function deployment(){
  const account='123456789012',bucket='private-test',revision='a'.repeat(40),table='arn:aws:dynamodb:us-east-2:'+account+':table/test';
  const outputs={PrivateBucketName:bucket,SessionTableName:'test',PublishedRevision:revision,FrontendUrl:'https://main.example.test',UploadPostUrl:'https://private-test.s3.us-east-2.amazonaws.com/'};
  const lambda=(name,timeout,handler)=>({FunctionName:name,FunctionArn:'arn:aws:lambda:us-east-2:'+account+':function:'+name,
    Runtime:'java21',Timeout:timeout,MemorySize:1024,Handler:handler,CodeSha256:name+'hash',Environment:{Variables:{
      PASOCLARO_RELEASE_SHA:revision,PASOCLARO_TABLE_NAME:'test',PASOCLARO_BUCKET_NAME:bucket,MAIN_CLASS:'com.pasoclaro.worker.WorkerApplication'}}});
  const api=lambda('api',25,'com.pasoclaro.api.config.StreamLambdaHandler::handleRequest');
  const worker=lambda('worker',90,'org.springframework.cloud.function.adapter.aws.FunctionInvoker::handleRequest');
  const statement=(Action,Resource,Condition)=>({Effect:'Allow',Action,Resource,...(Condition?{Condition}:{})});
  const policy=isWorker=>({Statement:[
    statement(isWorker?['dynamodb:GetItem','dynamodb:PutItem','dynamodb:UpdateItem','dynamodb:DeleteItem']:
      ['dynamodb:GetItem','dynamodb:PutItem','dynamodb:UpdateItem','dynamodb:DeleteItem','dynamodb:Query'],table),
    statement(['s3:GetObject','s3:GetObjectVersion'],(isWorker?['uploads/*','analyses/*','guides/*']:['uploads/*','exports/*','guides/*','templates/taller-demo/v1/*']).map(p=>'arn:aws:s3:::'+bucket+'/'+p)),
    statement('s3:PutObject',(isWorker?['analyses/*','guides/*']:['uploads/*','exports/*']).map(p=>'arn:aws:s3:::'+bucket+'/'+p)),
    statement('s3:DeleteObjectVersion',(isWorker?['uploads/*','analyses/*','guides/*']:['uploads/*','analyses/*','exports/*']).map(p=>'arn:aws:s3:::'+bucket+'/'+p)),
    statement(['s3:ListBucket','s3:ListBucketVersions'],'arn:aws:s3:::'+bucket,{StringLike:{'s3:prefix':isWorker?['uploads/*','analyses/*','guides/*']:['uploads/*','analyses/*','exports/*','templates/taller-demo/v1/*']}}),
    statement(['logs:CreateLogStream','logs:PutLogEvents'],'arn:aws:logs:us-east-2:'+account+':log-group:/aws/lambda/'+(isWorker?'worker':'api')+':*'),
    ...(isWorker?[statement('textract:DetectDocumentText','*'),statement('bedrock:InvokeModel','arn:aws:bedrock:us-east-2::foundation-model/amazon.nova-lite-v1:0')]:[])]});
  return {region:'us-east-2',mode:'Deployed',expectedRevision:revision,outputs,physicalBucket:bucket,accountId:account,
    publicAccess:{PublicAccessBlockConfiguration:{BlockPublicAcls:true,IgnorePublicAcls:true,BlockPublicPolicy:true,RestrictPublicBuckets:true}},
    versioning:{Status:'Enabled'},encryption:{ServerSideEncryptionConfiguration:{Rules:[{ApplyServerSideEncryptionByDefault:{SSEAlgorithm:'AES256'}}]}},
    bucketPolicy:{Statement:[{Effect:'Deny',Condition:{Bool:{'aws:SecureTransport':'false'}}}]},
    lifecycle:{Rules:['uploads/','analyses/','exports/'].flatMap(Prefix=>[
      {Status:'Enabled',Prefix,Expiration:{Days:1},NoncurrentVersionExpiration:{NoncurrentDays:1}},
      {Status:'Enabled',Prefix,Expiration:{ExpiredObjectDeleteMarker:true}}])},
    notifications:{LambdaFunctionConfigurations:[{LambdaFunctionArn:worker.FunctionArn,Events:['s3:ObjectCreated:*'],Filter:{Key:{FilterRules:[{Name:'prefix',Value:'uploads/'}]}}}]},
    workerPermission:{Statement:[{Principal:{Service:'s3.amazonaws.com'},Action:'lambda:InvokeFunction',Condition:{ArnLike:{'AWS:SourceArn':'arn:aws:s3:::'+bucket},StringEquals:{'AWS:SourceAccount':account}}}]},
    api,worker,apiExpectedSha256:'apihash',workerExpectedSha256:'workerhash',apiConcurrency:{},workerConcurrency:{},
    apiProvisioned:{ProvisionedConcurrencyConfigs:[]},workerProvisioned:{ProvisionedConcurrencyConfigs:[]},
    logGroups:{logGroups:[api,worker].map(f=>({logGroupName:'/aws/lambda/'+f.FunctionName,retentionInDays:7}))},
    accountQuota:{AccountLimit:{ConcurrentExecutions:10}},async:{MaximumRetryAttempts:0,MaximumEventAgeInSeconds:120},
    table:{Table:{TableArn:table,BillingModeSummary:{BillingMode:'PAY_PER_REQUEST'}}},ttl:{TimeToLiveDescription:{TimeToLiveStatus:'ENABLED',AttributeName:'expiresAt'}},
    apiManaged:{AttachedPolicies:[]},workerManaged:{AttachedPolicies:[]},apiPolicy:policy(false),workerPolicy:policy(true),
    cors:{CORSRules:[{AllowedMethods:['POST'],AllowedOrigins:[outputs.FrontendUrl],AllowedHeaders:['Content-Type']}]},
    httpApi:{CorsConfiguration:{AllowOrigins:[outputs.FrontendUrl]}},stage:{DefaultRouteSettings:{ThrottlingRateLimit:5,ThrottlingBurstLimit:10}},
    budget:{Budget:{BudgetLimit:{Amount:'10',Unit:'USD'},TimeUnit:'MONTHLY'}},budgetNotices:{Notifications:[50,80,100].map(Threshold=>({Threshold}))},
    amplify:{app:{customHeaders:"https://private-test.s3.us-east-2.amazonaws.com; frame-ancestors 'none'"}}};
}
test('deployed audit checks exact resources, roles, code hashes, notification and boundaries',()=>{
  const data=deployment(),result=auditDocumentDeployment(data);
  assert.equal(result.result,'PASS',JSON.stringify(result.checks));
  for(const mutate of [
    o=>{o.physicalBucket='other';},o=>{o.worker.CodeSha256='wrong';},o=>{o.workerConcurrency.ReservedConcurrentExecutions=2;},
    o=>{o.workerPolicy.Statement.push({Effect:'Allow',Action:'bedrock:*',Resource:'*'});},
    o=>{o.apiPolicy.Statement[1].Resource=['arn:aws:s3:::private-test/*'];},
    o=>{o.notifications.LambdaFunctionConfigurations[0].Events=['s3:ObjectCreated:Post'];},
    o=>{o.cors.CORSRules[0].AllowedOrigins=['*'];},o=>{o.budget.Budget.CostFilters={TagKeyValue:['Project$PasoClaro']};},
    o=>{o.worker.Environment.Variables.PASOCLARO_RELEASE_SHA='b'.repeat(40);} ]){
    const altered=structuredClone(data);mutate(altered);assert.equal(auditDocumentDeployment(altered).result,'FAIL');
  }
});
test('change set cannot replace stateful resources or substitute the private bucket/revision',()=>{
  const data={mode:'ChangeSet',region:'us-east-2',expectedRevision:'a'.repeat(40),outputs:{PrivateBucketName:'private-test'},
    physicalBucket:'private-test',artifactVerified:true,changeSet:{Status:'CREATE_COMPLETE',ExecutionStatus:'AVAILABLE',
      Changes:[{ResourceChange:{LogicalResourceId:'PrivateBucket',Action:'Modify',Replacement:'False'}}],
      Parameters:[{ParameterKey:'ExistingPrivateBucketName',ParameterValue:'private-test'},
        {ParameterKey:'SourceRevision',ParameterValue:'a'.repeat(40)},{ParameterKey:'UseReservedConcurrency',ParameterValue:'false'},{ParameterKey:'EnableDocumentEvents',ParameterValue:'false'}]}};
  assert.equal(auditDocumentDeployment(data).result,'CHANGESET_PASS');
  data.changeSet.Changes[0].ResourceChange.Replacement='Conditional';assert.equal(auditDocumentDeployment(data).result,'FAIL');
});
