import {readFile,writeFile,mkdir} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {verifyOwnedRetry} from './document-fault-probe.mjs';
import {fixture,makeTransport,runCase,check} from './document-toolkit.mjs';
export async function runSmoke(transport,files,options={}){
  const cases=[];for(const file of files)cases.push(await runCase(transport,file,{...options,onReady:file.id==='P01'?options.onReady:undefined,journey:file.id==='P01'||file.id==='P05'}));
  return {result:cases.length===16 && cases.every(c=>c.result==='PASS' && c.revoked)?'PASS':'FAIL',cases,observedAt:new Date().toISOString()};
}
async function main(){
  const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
  const args=process.argv.slice(2);check(args.length===4 && args[0]==='--outputs' && args[2]==='--output','ARGUMENTS');
  const outputs=JSON.parse(await readFile(args[1],'utf8'));
  const manifest=JSON.parse(await readFile(path.join(root,'tests/fixtures/documents/manifest.json'),'utf8'));
  const files=await Promise.all(manifest.documents.map(entry=>fixture(root,entry)));
  const transport=makeTransport(outputs),execute=promisify(execFile);
  const aws=async parameters=>{
    const result=await execute('aws',[...parameters,'--profile','hackaton-aws-codigo-facilito','--region','us-east-2','--output','json','--no-cli-pager'],
      {windowsHide:true,timeout:60000,maxBuffer:4*1024*1024});
    return result.stdout.trim()?JSON.parse(result.stdout):{};
  };
  const report=await runSmoke(transport,files,{onReady:access=>verifyOwnedRetry(transport,aws,outputs,access)});
  Object.assign(report,{sourceRevision:outputs.PublishedRevision,provenance:'AWS_PUBLIC_API',region:'us-east-2'});
  await mkdir(path.dirname(path.resolve(args[3])),{recursive:true});await writeFile(args[3],JSON.stringify(report,null,2)+'\n');
  console.log(report.result+': '+report.cases.length+' casos; sin credenciales en el informe');
  if(report.result!=='PASS')process.exitCode=1;
}
if(process.argv[1] && import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)main().catch(()=>{console.error('BLOCKED: smoke no confirmado');process.exitCode=1;});
