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
  const names=new Set([...Object.keys(schema.assetHashes??{}),...Object.keys(hashes)]);
  const mismatches=[...names].filter(name=>schema.assetHashes?.[name]!==hashes[name]);
  if(mismatches.length)
    throw new Error('Manifiesto distinto: '+JSON.stringify(mismatches.map(name=>({
      name,expected:schema.assetHashes?.[name],actual:hashes[name],
    }))));
  console.log('Template v1: 5 hashes verificados; schema.json excluido del auto-hash.');
} else {
  schema.assetHashes=hashes;
  await writeFile(schemaPath,JSON.stringify(schema,null,2)+'\n');
  console.log('Manifiesto v1 fijado.');
}
