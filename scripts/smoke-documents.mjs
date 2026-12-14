import {readFile,writeFile,mkdir} from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {verifyOwnedRetry} from './document-fault-probe.mjs';
import {fixture,makeTransport,runCase,check,create,verifyToolProvenance} from './document-toolkit.mjs';
export async function runSmoke(transport,files,options={}){
  const cases=[];let access=null,group=[];
  async function close(){
    if(!access)return;
    let revoked=false;try{revoked=(await transport.call('DELETE','/sessions/'+access.id,{access})).status===204;}catch{}
    for(const entry of group){entry.revoked=revoked;if(!revoked)entry.result='FAIL';}
    access=null;group=[];
  }
  try{
    for(const file of files){
      if(file.id==='P01' || file.id==='P05'){
        await close();cases.push(await runCase(transport,file,{...options,onReady:file.id==='P01'?options.onReady:undefined,journey:true}));continue;
      }
      if(!access)access=await create(transport);
      const observed=await runCase(transport,file,{...options,onReady:undefined,existing:access,keepSession:true});
      cases.push(observed);group.push(observed);
      if(group.length===3 || observed.result!=='PASS')await close();
    }
  }finally{await close();}
  return {result:cases.length===16 && cases.every(c=>c.result==='PASS' && c.revoked)?'PASS':'FAIL',cases,observedAt:new Date().toISOString()};
}
async function main(){
  const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
  const args=process.argv.slice(2);check(args.length===4 && args[0]==='--outputs' && args[2]==='--output','ARGUMENTS');
  const outputs=JSON.parse(await readFile(args[1],'utf8'));
  await verifyToolProvenance(root,outputs);
  const manifest=JSON.parse(await readFile(path.join(root,'tests/fixtures/documents/manifest.json'),'utf8'));
  const files=await Promise.all(manifest.documents.map(entry=>fixture(root,entry)));
  const transport=makeTransport(outputs),execute=promisify(execFile);
  const aws=async parameters=>{
    const result=await execute('aws',[...parameters,'--profile','hackaton-aws-codigo-facilito','--region','us-east-2','--output','json','--no-cli-pager'],
      {windowsHide:true,timeout:60000,maxBuffer:4*1024*1024});
    return result.stdout.trim()?JSON.parse(result.stdout):{};
  };
  const verifyPdf=async(bytes,id)=>{
    check(process.env.JAVA_HOME,'JAVA_HOME21_REQUIRED');
    const directory=path.join(root,'.local/verification');await mkdir(directory,{recursive:true});
    const pdf=path.join(directory,id+'-completed.pdf'),parsed=path.join(directory,id+'-pdf-fields.json');await writeFile(pdf,bytes);
    const cp=[path.join(root,'classes'),path.resolve(root,'../worker-runtime'),path.resolve(root,'../worker-runtime/lib/*')].join(path.delimiter);
    await execute(path.join(process.env.JAVA_HOME,'bin',process.platform==='win32'?'java.exe':'java'),['-cp',cp,'InspectPublicPdf',pdf,parsed],{windowsHide:true,timeout:30000});
    const result=JSON.parse(await readFile(parsed,'utf8'));
    const expected={nombreCompleto:'Ana Prueba Demo',domicilio:'Calle Ejemplo s/n',distrito:'Centro',taller:'Manualidades',turno:'Tarde (15:00–17:00)',apoyoPreferido:'No indicado'};
    check(result.pages===1 && Object.entries(expected).every(([key,value])=>result.fields[key]===value),'PDF_FIELDS_OR_PAGE_COUNT');
  };
  const report=await runSmoke(transport,files,{verifyPdf,onReady:access=>verifyOwnedRetry(transport,aws,outputs,access)});
  Object.assign(report,{sourceRevision:outputs.PublishedRevision,provenance:'AWS_PUBLIC_API',region:'us-east-2'});
  await mkdir(path.dirname(path.resolve(args[3])),{recursive:true});await writeFile(args[3],JSON.stringify(report,null,2)+'\n');
  console.log(report.result+': '+report.cases.length+' casos; sin credenciales en el informe');
  if(report.result!=='PASS')process.exitCode=1;
}
if(process.argv[1] && import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)main().catch(()=>{console.error('BLOCKED: smoke no confirmado');process.exitCode=1;});
