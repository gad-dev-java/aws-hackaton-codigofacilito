const fs=require('node:fs');
const path=require('node:path');
const crypto=require('node:crypto');
const {chromium}=require('../frontend/node_modules/playwright');
const {expect}=require('../frontend/node_modules/@playwright/test');
const root=path.resolve(__dirname,'..');
const outputs=JSON.parse(fs.readFileSync(path.join(root,'.local/verification/deployment-outputs.json'),'utf8'));
const base=outputs.ApiBaseUrl,site=outputs.FrontendUrl;

const result={frontendUrl:site,apiBaseUrl:base,checks:[],warmGetMilliseconds:[],consoleErrors:[]};
function check(name,condition){if(!condition)throw new Error('FAIL: '+name);result.checks.push(name);}
async function waitUrl(page,pattern){await page.waitForURL(pattern,{timeout:30000});}
async function go(page,label){await page.getByRole('button',{name:label,exact:false}).click();}
async function http(route,token,method='GET'){
  return fetch(base+route,{method,headers:token?{Authorization:'Bearer '+token}:{}});
}
(async()=>{
  const first=performance.now();
  const health=await fetch(base.replace(/\/api\/v1$/,'/actuator/health'));
  result.firstObservedHealthMilliseconds=Math.round(performance.now()-first);
  check('health',health.status===200);
  const siteResponse=await fetch(site);
  check('site-security-headers',siteResponse.headers.get('x-content-type-options')==='nosniff' && siteResponse.headers.get('content-security-policy')?.includes("frame-ancestors 'none'"));
  const preflightHeaders={'Origin':site,'Access-Control-Request-Method':'PATCH','Access-Control-Request-Headers':'authorization,content-type,idempotency-key'};
  const cors=await fetch(base+'/sessions/00000000-0000-4000-8000-000000000000/answers',{method:'OPTIONS',headers:preflightHeaders});
  check('cors-allowed',cors.headers.get('access-control-allow-origin')===site);
  const foreign=await fetch(base+'/sessions/00000000-0000-4000-8000-000000000000/answers',{method:'OPTIONS',headers:{...preflightHeaders,Origin:'https://example.org'}});
  check('cors-foreign-denied',foreign.headers.get('access-control-allow-origin')===null);
  const browser=await chromium.launch();
  const context=await browser.newContext({acceptDownloads:true});
  let page=await context.newPage();
  page.on('pageerror',error=>result.consoleErrors.push(error.message));
  await page.goto(site);
  await page.getByRole('link',{name:'Comenzar el ejemplo'}).click();
  await go(page,'Empezar las preguntas');await waitUrl(page,/\/responder\/nombreCompleto$/);
  await go(page,'Guardar y continuar');
  await expect(page.locator('#answer-validation')).toHaveText('Escribe un nombre inventado.');
  check('client-required-error',true);
  await page.getByLabel('Nombre de prueba',{exact:true}).fill('Nora Demo AWS');
  await go(page,'Guardar y continuar');await waitUrl(page,/\/domicilio$/);
  await page.getByLabel('Domicilio ficticio',{exact:true}).fill('Calle Nube 123');
  await go(page,'Guardar y continuar');await waitUrl(page,/\/distrito$/);
  await page.getByLabel('Centro',{exact:true}).check();
  await go(page,'Guardar y continuar');await waitUrl(page,/\/taller$/);
  const access=await page.evaluate(()=>JSON.parse(localStorage.getItem('pasoclaro.access.v1')));
  check('credential-only',Object.keys(access).sort().join(',')==='expiresAt,sessionId,token');
  fs.writeFileSync(path.join(root,'.local/verification/public-session-access.json'),JSON.stringify(access));
  await page.close();page=await context.newPage();
  page.on('pageerror',error=>result.consoleErrors.push(error.message));
  await page.goto(site);
  await page.getByRole('link',{name:'Retomar mi avance'}).click();
  await page.getByText('3 de 6',{exact:true}).waitFor();
  await go(page,'Continuar donde lo dejé');await waitUrl(page,/\/taller$/);
  check('recovery-three-fields',true);
  await page.getByLabel('Manualidades',{exact:true}).check();
  await go(page,'Guardar y continuar');await waitUrl(page,/\/turno$/);
  await page.getByLabel('Tarde (15:00–17:00)',{exact:true}).check();
  await go(page,'Guardar y continuar');await waitUrl(page,/\/apoyoPreferido$/);
  await go(page,'Omitir y continuar');await waitUrl(page,/\/revision$/);
  await page.getByLabel('Revisé las respuestas').check();
  await go(page,'Generar mi PDF de prueba');await waitUrl(page,/\/resultado$/);
  const beforeResponse=await http('/sessions/'+access.sessionId,access.token);
  check('session-no-store',beforeResponse.headers.get('cache-control')?.includes('no-store'));
  const before=await beforeResponse.json();
  const oldPath=before.export.resource.downloadPath;
  await page.getByRole('link',{name:'Revisar o corregir respuestas'}).click();
  await page.getByRole('link',{name:'Editar Nombre de prueba',exact:true}).click();
  await page.getByLabel('Nombre de prueba',{exact:true}).fill('Nora Corregida Demo');
  await go(page,'Guardar y continuar');await waitUrl(page,/\/revision/);
  check('old-pdf-outdated',(await http(oldPath,access.token)).status===409);
  await page.getByLabel('Revisé las respuestas').check();
  await go(page,'Generar mi PDF de prueba');await waitUrl(page,/\/resultado$/);
  const downloadPromise=page.waitForEvent('download');
  await go(page,'Descargar PDF');const download=await downloadPromise;
  await download.saveAs(path.join(root,'.local/verification/aws-public.pdf'));
  const bytes=fs.readFileSync(path.join(root,'.local/verification/aws-public.pdf'));
  check('pdf-bytes',bytes.subarray(0,5).toString()==='%PDF-' && bytes.length<=2097152);
  check('pdf-name',download.suggestedFilename()==='inscripcion-taller-demo-v1.pdf');
  result.pdfBytes=bytes.length;result.pdfSha256=crypto.createHash('sha256').update(bytes).digest('hex');
  const wrong=crypto.randomBytes(32).toString('base64url');
  check('foreign-token',(await http('/sessions/'+access.sessionId,wrong)).status===404);
  check('anonymous',(await http('/sessions/'+access.sessionId,null)).status===401);
  for(let i=0;i<10;i++){
    await new Promise(resolve=>setTimeout(resolve,300));
    const start=performance.now();const response=await http('/sessions/'+access.sessionId,access.token);
    check('warm-get-'+i,response.status===200);result.warmGetMilliseconds.push(Math.round(performance.now()-start));
  }
  const snapshot=await (await http('/sessions/'+access.sessionId,access.token)).json();
  result.expectedPdfFields={nombreCompleto:'Nora Corregida Demo',domicilio:'Calle Nube 123',distrito:'Centro',
    taller:'Manualidades',turno:'Tarde (15:00–17:00)',apoyoPreferido:'No indicado'};
  result.revision=snapshot.revision;
  check('snapshot-revision',snapshot.revision===7 && snapshot.answers.turno.value==='tarde');
  check('delete',(await http('/sessions/'+access.sessionId,access.token,'DELETE')).status===204);
  check('delete-repeated',(await http('/sessions/'+access.sessionId,access.token,'DELETE')).status===204);
  check('revoked-snapshot',(await http('/sessions/'+access.sessionId,access.token)).status===410);
  check('revoked-pdf',(await http(snapshot.export.resource.downloadPath,access.token)).status===410);
  await page.reload();await waitUrl(page,/\/avance-no-disponible$/);
  check('revoked-ui-clears-access',await page.evaluate(()=>localStorage.getItem('pasoclaro.access.v1'))===null);
  check('no-script-errors',result.consoleErrors.length===0);
  await browser.close();
  result.result='PASS';result.observedAt=new Date().toISOString();
  fs.writeFileSync(path.join(root,'.local/verification/aws-001.json'),JSON.stringify(result,null,2));
  console.log(result.result+': '+result.checks.length+' comprobaciones públicas; PDF '+bytes.length+' bytes.');
})().catch(error=>{result.result='FAIL';result.failure=error.message;fs.writeFileSync(path.join(root,'.local/verification/aws-smoke-failure.json'),JSON.stringify(result,null,2));console.error(error.message);process.exit(1);});
