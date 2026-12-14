import {test} from 'node:test';
import assert from 'node:assert/strict';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {mkdtemp,rm} from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {randomUUID} from 'node:crypto';
import {invalidatePendingDocuments} from '../drain-documents.mjs';
const execute=promisify(execFile);
const localEnvironment={...process.env,AWS_ACCESS_KEY_ID:'local',AWS_SECRET_ACCESS_KEY:'local',AWS_EC2_METADATA_DISABLED:'true'};
delete localEnvironment.AWS_PROFILE;delete localEnvironment.AWS_DEFAULT_PROFILE;delete localEnvironment.AWS_SESSION_TOKEN;
test('operator drain CAS runs against real DynamoDB Local and preserves001 fields',{skip:process.env.DOCUMENT_DYNAMO_LOCAL_TEST!=='1'},async()=>{
  const table='pasoclaro-drain-test-'+randomUUID(),session=randomUUID(),document=randomUUID();
  const value=S=>({S}),number=N=>({N:String(N)});
  const aws=async args=>{
    const result=await execute('aws',[...args,'--endpoint-url','http://127.0.0.1:8000','--region','us-east-2','--output','json','--no-cli-pager'],
      {windowsHide:true,timeout:30000,env:localEnvironment});
    return result.stdout.trim()?JSON.parse(result.stdout):{};
  };
  await aws(['dynamodb','create-table','--table-name',table,'--billing-mode','PAY_PER_REQUEST',
    '--attribute-definitions','AttributeName=PK,AttributeType=S','AttributeName=SK,AttributeType=S',
    '--key-schema','AttributeName=PK,KeyType=HASH','AttributeName=SK,KeyType=RANGE']);
  const put=Item=>aws(['dynamodb','put-item','--table-name',table,'--item',JSON.stringify(Item)]);
  const key=SK=>({PK:value('SESSION#'+session),SK:value(SK)});
  try{
    await put({PK:value('CONTROL#DEMO'),SK:value('LIMITS'),enabled:{BOOL:false},sessionsCreated:number(7),analysisAttempts:number(1),bedrockInvocations:number(2)});
    const meta={...key('META'),accessState:value('ACTIVE'),tokenHash:value('f'.repeat(64)),expiresAt:number(Math.floor(Date.now()/1000)+86400),
      inputMode:value('UPLOAD'),activeDocument:{M:{documentId:value(document),status:value('ANALYZING')}},
      stateVersion:number(3),revision:number(6),updatedAt:value('2026-01-01T00:00:00Z'),
      answers:{M:{nombreCompleto:{M:{value:value('Prueba Demo')}}}},usage:{M:{documentAttempts:number(1)}},export:{M:{exportId:value(randomUUID())}}};
    await put(meta);await put({...key('DOC#'+document),documentId:value(document),status:value('ANALYZING'),updatedAt:meta.updatedAt,
      original:{M:{versionId:value('fictional-version')}},leaseUntil:value('2026-01-01T00:00:00Z')});
    const report=await invalidatePendingDocuments(aws,table);assert.equal(report.invalidated,1);assert.equal(report.liveLeases,0);
    const {Item:after}=await aws(['dynamodb','get-item','--table-name',table,'--key',JSON.stringify(key('META')),'--consistent-read']);
    for(const name of ['answers','usage','revision','expiresAt','tokenHash','export'])assert.deepEqual(after[name],meta[name]);
    assert.equal(after.stateVersion.N,'4');assert.equal(after.activeDocument.M.status.S,'FAILED');assert.equal(after.guide.M.status.S,'FAILED');
    assert.equal((await invalidatePendingDocuments(aws,table)).invalidated,0);
    const work=await mkdtemp(path.join(os.tmpdir(),'pasoclaro-control-'));
    assert.ok(path.resolve(work).startsWith(path.resolve(os.tmpdir())+path.sep));
    try{
      const script=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../init-demo-control.ps1');
      const command="function aws { $forward=@();for($i=0;$i -lt $args.Count;$i++){if($args[$i] -eq '--profile'){$i++;continue};$forward+=@($args[$i])}; & $env:LOCAL_AWS_BINARY @forward --endpoint-url http://127.0.0.1:8000 }; & $env:LOCAL_INIT_SCRIPT -AwsProfile local -TableName $env:LOCAL_TEST_TABLE -Region us-east-2 -WorkDirectory $env:LOCAL_TEST_WORK -RequireExisting";
      const binary=await execute('pwsh',['-NoProfile','-Command','(Get-Command aws -CommandType Application).Source'],{windowsHide:true});
      const invoke=()=>execute('pwsh',['-NoProfile','-Command',command],{windowsHide:true,timeout:30000,
        env:{...localEnvironment,LOCAL_AWS_BINARY:binary.stdout.trim(),LOCAL_INIT_SCRIPT:script,LOCAL_TEST_TABLE:table,LOCAL_TEST_WORK:work}});
      await invoke();
      const controlKey=JSON.stringify({PK:value('CONTROL#DEMO'),SK:value('LIMITS')});
      const {Item:control}=await aws(['dynamodb','get-item','--table-name',table,'--key',controlKey,'--consistent-read']);
      assert.equal(control.enabled.BOOL,false);assert.equal(control.sessionsCreated.N,'7');assert.equal(control.analysisAttempts.N,'1');assert.equal(control.bedrockInvocations.N,'2');
      await aws(['dynamodb','delete-item','--table-name',table,'--key',controlKey]);
      await assert.rejects(invoke);
      assert.equal((await aws(['dynamodb','get-item','--table-name',table,'--key',controlKey,'--consistent-read'])).Item,undefined);
    }finally{await rm(work,{recursive:true,force:true});}

  }finally{await aws(['dynamodb','delete-table','--table-name',table]);}
});
