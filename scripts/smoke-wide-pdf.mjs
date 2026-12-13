import { readFile, writeFile, mkdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { randomUUID, createHash } from 'node:crypto';

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const directory=path.join(root,'.local/verification');
const check=(condition,message)=>{if(!condition)throw Error(message);};
let access=null,previousStart=0;
const report={result:'FAIL',observedAt:new Date().toISOString(),cleanupSucceeded:false};

async function main() {
  await mkdir(directory,{recursive:true});
  const local=process.argv[2]==='--local';
  check(process.argv.length===(local?3:2),'Use no arguments for AWS, or --local for localhost.');
  const outputs=local?{ApiBaseUrl:'http://localhost:8080/api/v1',PublishedRevision:'local'}
    :JSON.parse(await readFile(path.join(directory,'deployment-outputs.json'),'utf8'));
  const base=outputs.ApiBaseUrl,parsed=new URL(base);
  check((parsed.protocol==='https:' || local && parsed.protocol==='http:' && parsed.hostname==='localhost')
    && !parsed.username && !parsed.password && !parsed.search && !parsed.hash && parsed.pathname==='/api/v1','Invalid API base');
  report.sourceRevision=outputs.PublishedRevision;report.apiBaseUrl=base;
  async function request(method,route,body,status=200) {
    await new Promise(resolve=>setTimeout(resolve,Math.max(0,350-(performance.now()-previousStart))));
    previousStart=performance.now();
    const headers={};if(access)headers.Authorization='Bearer '+access.token;
    if(body)headers['Content-Type']='application/json';
    if(method==='PATCH' || route.endsWith('/export'))headers['Idempotency-Key']=randomUUID();
    const response=await fetch(base+route,{method,headers,body:body?JSON.stringify(body):undefined,signal:AbortSignal.timeout(28000)});
    check(response.status===status,`Unexpected HTTP ${response.status} in ${method} verification`);
    return response;
  }
  try {
    const creation=await request('POST','/sessions',{templateId:'taller-demo',templateVersion:'v1',inputMode:'EXAMPLE'},201);
    const created=await creation.json();access={id:created.session.sessionId,token:created.accessToken};
    const fields=[['nombreCompleto','\u01C4'.repeat(80)],['domicilio','\uA74E'.repeat(140)],
      ['distrito','centro'],['taller','manualidades'],['turno','tarde']];
    let revision=0;
    for(const [field,value] of fields) {
      const saved=await (await request('PATCH',`/sessions/${access.id}/answers/${field}`,
        {value,confirmed:true,expectedRevision:revision})).json();
      check(saved.revision===++revision && saved.answers[field].value===value,'Confirmed maximum value differs');
    }
    const exported=await (await request('POST',`/sessions/${access.id}/export`,{expectedRevision:revision,reviewConfirmed:true})).json();
    check(exported.revision===revision && exported.downloadPath===`/sessions/${access.id}/exports/${exported.exportId}/content`
      && /^[0-9a-f-]{36}$/i.test(exported.exportId),'Unexpected export identity');
    const download=await request('GET',exported.downloadPath);
    check(download.headers.get('Content-Type')?.split(';')[0]==='application/pdf','Unexpected PDF media type');
    const pdf=Buffer.from(await download.arrayBuffer());
    check(pdf.subarray(0,5).toString()==='%PDF-' && pdf.length<=2097152,'Invalid maximum-value PDF');
    await writeFile(path.join(directory,'wide-public.pdf'),pdf);
    report.pdfBytes=pdf.length;report.pdfSha256=createHash('sha256').update(pdf).digest('hex');
    report.nameGraphemes=80;report.addressGraphemes=140;report.confirmedFields=5;report.answerRevision=revision;
    report.result='PASS';
  } catch(error) {report.failure=error.message;}
  finally {
    if(access) {
      try {await request('DELETE',`/sessions/${access.id}`,undefined,204);report.cleanupSucceeded=true;}
      catch {report.cleanupFailure=true;}
    }
    if(!report.cleanupSucceeded)report.result='FAIL';
    await writeFile(path.join(directory,'wide-public-summary.json'),JSON.stringify(report,null,2)+'\n');
  }
  console.log(`${report.result}: admitted 80/140-grapheme values, PDF ${report.pdfBytes??0} bytes, cleanup ${report.cleanupSucceeded}`);
  if(report.result!=='PASS')process.exitCode=1;
}
main().catch(error=>{console.error(error.message);process.exitCode=1;});
