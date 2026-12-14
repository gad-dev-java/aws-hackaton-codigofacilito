import http from 'node:http';
import {readFile,stat} from 'node:fs/promises';
import path from 'node:path';
const args=process.argv.slice(2);
if(args.length!==4 || args[0]!=='--directory' || args[2]!=='--port' || args[3]!=='4200')throw new Error('Explicit directory and local port4200 required');
const root=path.resolve(args[1]);
const types={'.html':'text/html','.js':'application/javascript','.css':'text/css','.json':'application/json','.pdf':'application/pdf','.ttf':'font/ttf','.svg':'image/svg+xml','.png':'image/png','.jpg':'image/jpeg'};
http.createServer(async(req,res)=>{
  try{
    const url=new URL(req.url,'http://localhost:4200'),name=decodeURIComponent(url.pathname);
    const file=path.resolve(root,'.'+name);
    if(!file.startsWith(root+path.sep) && file!==root){res.writeHead(403).end();return;}
    let target=file;
    try{if(!(await stat(target)).isFile())target=path.join(root,'index.html');}
    catch{if(path.extname(target)){res.writeHead(404).end();return;}target=path.join(root,'index.html');}
    const bytes=await readFile(target);res.writeHead(200,{'Content-Type':types[path.extname(target)]??'application/octet-stream','Cache-Control':'no-store'});res.end(bytes);
  }catch{res.writeHead(400).end();}
}).listen(4200,'localhost',()=>console.log('Serving verified artifact on localhost4200'));
