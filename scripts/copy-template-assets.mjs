import { spawnSync } from 'node:child_process';
import { cp, mkdir, readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { createHash } from 'node:crypto';
const root=fileURLToPath(new URL('../',import.meta.url));
const check=spawnSync(process.execPath,[path.join(root,'scripts/finalize-template-manifest.mjs'),'--check'],{stdio:'inherit'});
if(check.status!==0) process.exit(check.status??1);
const template=path.join(root,'templates/taller-demo/v1');
const profile=JSON.parse(await readFile(path.join(template,'recognition-profile.json'),'utf8'));
const schema=JSON.parse(await readFile(path.join(template,'schema.json'),'utf8'));
const pdfHash=createHash('sha256').update(await readFile(path.join(template,'form.pdf'))).digest('hex');
if(profile.sourcePdfSha256!==pdfHash || profile.fields.length!==schema.fields.length ||
   profile.fields.some((field,index)=>field.fieldId!==schema.fields[index].id ||
     field.label!==schema.fields[index].label || field.instructionId!==schema.fields[index].instruction.id ||
     field.instructionText!==schema.fields[index].instruction.text)) {
  throw new Error('El perfil OCR no corresponde al PDF y las instrucciones revisadas');
}
const destination=path.join(root,'frontend/.generated/templates');
await mkdir(destination,{recursive:true});
await cp(path.join(root,'templates'),destination,{recursive:true,force:true});
