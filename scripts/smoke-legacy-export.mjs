import { readFile, writeFile, mkdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { randomUUID } from 'node:crypto';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const directory=path.join(root,'.local/verification');
const mode=process.argv[2];
const check=(condition,message)=>{if(!condition)throw Error(message);};
let previous=0;
async function request(base,method,route,token,body) {
  await new Promise(resolve=>setTimeout(resolve,Math.max(0,400-(performance.now()-previous))));
  previous=performance.now();
  const headers={};if(token)headers.Authorization='Bearer '+token;
  if(body){headers['Content-Type']='application/json';headers['Idempotency-Key']=randomUUID();}
  return fetch(base+route,{method,headers,body:body?JSON.stringify(body):undefined,signal:AbortSignal.timeout(28000)});
}
try {
  await mkdir(directory,{recursive:true});
  const outputs=JSON.parse(await readFile(path.join(directory,'deployment-outputs.json'),'utf8'));
  if(mode==='prepare') {
    const created=await request(outputs.ApiBaseUrl,'POST','/sessions',null,{templateId:'taller-demo',templateVersion:'v1',inputMode:'EXAMPLE'});
    check(created.status===201,'Legacy session creation failed');const data=await created.json();
    const access={apiBaseUrl:outputs.ApiBaseUrl,sessionId:data.session.sessionId,token:data.accessToken,previousRevision:outputs.PublishedRevision};
    // Save the test access before further work, so a failed preparation can be cleaned up.
    await writeFile(path.join(directory,'legacy-session-access-private.json'),JSON.stringify(access));
    let revision=0;
    for(const [field,value] of [['nombreCompleto','Persona Migracion Demo'],['domicilio','Calle Migracion 123'],['distrito','norte'],['taller','manualidades'],['turno','manana']]) {
      const saved=await request(access.apiBaseUrl,'PATCH',`/sessions/${access.sessionId}/answers/${field}`,access.token,
        {value,confirmed:true,expectedRevision:revision++});check(saved.status===200,'Legacy answer was not saved');await saved.arrayBuffer();
    }
    const exported=await request(access.apiBaseUrl,'POST',`/sessions/${access.sessionId}/export`,access.token,{expectedRevision:revision,reviewConfirmed:true});
    check(exported.status===200,'Legacy export failed');access.export=await exported.json();
    const snapshot=await request(access.apiBaseUrl,'GET',`/sessions/${access.sessionId}`,access.token);
    check(snapshot.status===200,'Legacy snapshot failed');access.answers=(await snapshot.json()).answers;
    await writeFile(path.join(directory,'legacy-session-access-private.json'),JSON.stringify(access));
    console.log('PREPARED: owned legacy session with five confirmed answers and PDF.');
  } else if(mode==='verify') {
    const access=JSON.parse(await readFile(path.join(directory,'legacy-session-access-private.json'),'utf8'));
    check(access.apiBaseUrl===outputs.ApiBaseUrl,'Migration must verify the original API');
    const response=await request(access.apiBaseUrl,'GET',`/sessions/${access.sessionId}`,access.token);
    check(response.status===200,'Migration snapshot unavailable');const before=await response.json();
    check(before.export.status==='OUTDATED' && before.progress.currentStep==='REVIEW','Legacy PDF must require regeneration');
    check(JSON.stringify(before.answers)===JSON.stringify(access.answers),'Confirmed answers changed during migration');
    const old=await request(access.apiBaseUrl,'GET',access.export.downloadPath,access.token);
    check(old.status===409,'Legacy export must be outdated');await old.arrayBuffer();
    const generated=await request(access.apiBaseUrl,'POST',`/sessions/${access.sessionId}/export`,access.token,{expectedRevision:before.revision,reviewConfirmed:true});
    check(generated.status===200,'Compatible regeneration failed');const current=await generated.json();
    check(current.revision===before.revision && current.exportId!==access.export.exportId,'Regeneration must preserve revision and replace PDF');
    const download=await request(access.apiBaseUrl,'GET',current.downloadPath,access.token);
    check(download.status===200,'Regenerated download failed');const pdf=Buffer.from(await download.arrayBuffer());
    check(pdf.subarray(0,5).toString()==='%PDF-' && pdf.length<=2097152,'Invalid migrated PDF');
    await writeFile(path.join(directory,'legacy-migrated.pdf'),pdf);
    const afterResponse=await request(access.apiBaseUrl,'GET',`/sessions/${access.sessionId}`,access.token);
    check(afterResponse.status===200,'Final migration snapshot failed');const after=await afterResponse.json();
    check(after.export.status==='READY' && JSON.stringify(after.answers)===JSON.stringify(access.answers),'Migration lost answers');
    const deleted=await request(access.apiBaseUrl,'DELETE',`/sessions/${access.sessionId}`,access.token);
    check(deleted.status===204,'Migration test cleanup failed');
    await writeFile(path.join(directory,'legacy-migration.json'),JSON.stringify({result:'PASS',observedAt:new Date().toISOString(),
      sourceRevision:outputs.PublishedRevision,previousSourceRevision:access.previousRevision,revision:after.revision,
      answersPreserved:true,oldPdfStatus:old.status,newPdfBytes:pdf.length,cleanupSucceeded:true},null,2));
    console.log('PASS: legacy session regenerated its identified PDF without losing answers or revision; test session revoked.');
  } else throw Error('Use prepare before deployment, then verify after deployment.');
} catch(error) {console.error(error.message);process.exitCode=1;}
