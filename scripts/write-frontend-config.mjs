import { writeFile } from 'node:fs/promises';
const raw=process.env.API_BASE_URL;
if(!raw)throw new Error('Falta API_BASE_URL para el build publicado.');
const url=new URL(raw);
if(url.protocol!=='https:' || url.username || url.password || url.search || url.hash || url.pathname.replace(/\/$/,'')!=='/api/v1')
  throw new Error('API_BASE_URL no válida.');
await writeFile(new URL('../frontend/public/config.js',import.meta.url),
  'globalThis.PASOCLARO_CONFIG = Object.freeze('+JSON.stringify({API_BASE_URL:raw.replace(/\/$/,'')})+');\n');
