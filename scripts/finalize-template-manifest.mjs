import { readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
const root=fileURLToPath(new URL('../',import.meta.url));
const base=path.join(root,'templates/taller-demo/v1');
const files=['form.pdf','guide.json','text-rules.json','fonts/NotoSans-Regular.ttf','fonts/OFL.txt'];
const schemaPath=path.join(base,'schema.json');
const schema=JSON.parse(await readFile(schemaPath,'utf8'));
for(const name of ['guide.json','text-rules.json','fonts/OFL.txt']) {
  if((await readFile(path.join(base,name))).includes(13))throw new Error('El recurso debe usar LF antes de fijar hashes: '+name);
}
const hashes=Object.fromEntries(await Promise.all(files.map(async name =>
  [name,createHash('sha256').update(await readFile(path.join(base,name))).digest('hex')])));
const rules=JSON.parse(await readFile(path.join(base,'text-rules.json'),'utf8'));
if(hashes['fonts/NotoSans-Regular.ttf']!==rules.font.sha256) throw new Error('Fuente distinta de la revisión fijada.');
if(!(await readFile(path.join(base,'text-rules.json'))).equals(
  await readFile(path.join(root,'specs/001-formulario-guiado/contracts/text-rules.json'))))
  throw new Error('Repertorio distinto del contrato canónico.');
if(process.argv.includes('--check')) {
  if(JSON.stringify(schema.assetHashes)!==JSON.stringify(hashes))
    throw new Error('Recursos modificados o manifiesto incompleto. Revisar y finalizar explícitamente.');
  console.log('Template v1: 5 hashes verificados; schema.json excluido del auto-hash.');
} else {
  schema.assetHashes=hashes;
  await writeFile(schemaPath,JSON.stringify(schema,null,2)+'\n');
  console.log('Manifiesto v1 fijado.');
}
