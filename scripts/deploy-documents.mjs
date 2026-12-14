import {readFile,writeFile,mkdir,open,unlink} from 'node:fs/promises';
import path from 'node:path';
import {pathToFileURL} from 'node:url';
import {check,sha} from './document-toolkit.mjs';
import {publishProtocol} from './deployment-protocol.mjs';
import {deploymentPorts} from './document-deploy-ports.mjs';
async function main(){
  const args=process.argv.slice(2),values={};
  for(let i=0;i<args.length;i+=2){check(args[i]?.startsWith('--') && args[i+1] && !(args[i] in values),'ARGUMENTS');values[args[i]]=args[i+1];}
  const options={phase:values['--phase'],artifact:path.resolve(values['--artifact']),stage:path.resolve(values['--stage']),
    inputsPath:path.resolve(values['--inputs']),statePath:path.resolve(values['--state']),revision:values['--revision'],
    guideReviewPath:path.resolve(values['--guide-review'])};
  check(['Prepare','Apply','Enable','Recover'].includes(options.phase) && /^[a-f0-9]{40}$/.test(options.revision),'DEPLOYMENT_PHASE_OR_REVISION');
  const manifestHash=sha(await readFile(path.join(options.artifact,'release-manifest.json')));
  let record;try{record=JSON.parse(await readFile(options.statePath,'utf8'));}catch(error){if(error.code!=='ENOENT')throw error;record={};}
  if(record.artifactManifestSha256)check(record.artifactManifestSha256===manifestHash,'DEPLOYMENT_ARTIFACT_CHANGED');
  record.artifactManifestSha256=manifestHash;
  await mkdir(path.dirname(options.statePath),{recursive:true});const lock=options.statePath+'.running';
  try{const old=JSON.parse(await readFile(lock,'utf8'));try{process.kill(old.pid,0);throw new Error('ANOTHER_PUBLICATION_RUNNING');}
    catch(error){if(error.code!=='ESRCH')throw error;}await unlink(lock);}
  catch(error){if(error.code!=='ENOENT')throw error;}
  const handle=await open(lock,'wx');await handle.writeFile(JSON.stringify({pid:process.pid}));await handle.close();
  try{
    const ports=await deploymentPorts(options,record);
    await publishProtocol(options.phase,record,ports);
    console.log('Publicación '+record.phase+'; mutaciones '+(record.paused?'en pausa':'sin pausa de esta operación'));
  }finally{await unlink(lock);}
}
if(process.argv[1] && import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)main().catch(error=>{
  console.error('BLOCKED: '+(/^[A-Z0-9_]+$/.test(error.message)?error.message:'PUBLICATION_NOT_CONFIRMED'));process.exitCode=1;
});
