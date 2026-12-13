import { test,expect,Page } from '@playwright/test';
async function start(page:Page):Promise<void> {
  await page.goto('/preparar');await page.getByRole('button',{name:'Empezar las preguntas'}).click();
  await expect(page).toHaveURL(/\/responder\/nombreCompleto$/);
}
async function three(page:Page):Promise<void> {
  await start(page);
  await page.getByLabel('Nombre de prueba',{exact:true}).fill('Ana Demo');
  await page.getByRole('button',{name:'Guardar y continuar'}).click();
  await page.getByLabel('Domicilio ficticio',{exact:true}).fill('Calle Demo 123');
  await page.getByRole('button',{name:'Guardar y continuar'}).click();
  await page.getByLabel('Sur',{exact:true}).check();
  await page.getByRole('button',{name:'Guardar y continuar'}).click();
  await expect(page).toHaveURL(/\/responder\/taller$/);
}
async function access(page:Page) {
  return page.evaluate(()=>JSON.parse(localStorage.getItem('pasoclaro.access.v1')!));
}
test('reopens the same browser context and recovers three confirmed answers',async({page,context})=>{
  await three(page);await page.close();
  const reopened=await context.newPage();await reopened.goto('/');
  await reopened.getByRole('link',{name:'Retomar mi avance'}).click();
  await expect(reopened.getByText('3 de 6',{exact:true})).toBeVisible();
  await reopened.getByRole('button',{name:'Continuar donde lo dejé'}).click();
  await expect(reopened).toHaveURL(/\/responder\/taller$/);
  await expect(reopened.getByLabel('Manualidades',{exact:true})).not.toBeChecked();
});
test('lost acknowledgement retries exactly one committed intent',async({page})=>{
  await start(page);
  const keys:string[]=[];let lost=true;
  await page.route('**/sessions/*/answers/nombreCompleto',async route=>{
    keys.push(route.request().headers()['idempotency-key']);
    const response=await route.fetch();
    if(lost){lost=false;await route.abort('failed');}else await route.fulfill({response});
  });
  await page.getByLabel('Nombre de prueba',{exact:true}).fill('Ana Demo');
  await page.getByRole('button',{name:'Guardar y continuar'}).click();
  await expect(page.getByRole('button',{name:'Reintentar confirmación'})).toBeVisible();
  await page.getByRole('button',{name:'Reintentar confirmación'}).click();
  await expect(page).toHaveURL(/\/responder\/domicilio$/);
  expect(keys).toHaveLength(2);expect(keys[0]).toBe(keys[1]);
  const credential=await access(page);
  const response=await page.request.get('http://localhost:8080/api/v1/sessions/'+credential.sessionId,
    {headers:{Authorization:'Bearer '+credential.token}});
  expect((await response.json()).revision).toBe(1);
});
test('two tabs require an explicit decision after a revision conflict',async({page,context})=>{
  await start(page);
  const other=await context.newPage();await other.goto('/responder/nombreCompleto');
  await expect(other.getByLabel('Nombre de prueba',{exact:true})).toBeVisible();
  await page.getByLabel('Nombre de prueba',{exact:true}).fill('Ana Actual Demo');
  await page.getByRole('button',{name:'Guardar y continuar'}).click();
  await expect(page).toHaveURL(/\/domicilio$/);
  await other.getByLabel('Nombre de prueba',{exact:true}).fill('Ana Otra Demo');
  await other.getByRole('button',{name:'Guardar y continuar'}).click();
  await expect(other.getByText('Conservamos tu cambio sin confirmar.',{exact:false})).toBeVisible();
  await expect(other.getByLabel('Nombre de prueba',{exact:true})).toHaveValue('Ana Otra Demo');
  await other.getByRole('button',{name:'Usar respuesta guardada'}).click();
  await expect(other).toHaveURL(/\/domicilio$/);
  const credential=await access(other);
  const state=await other.request.get('http://localhost:8080/api/v1/sessions/'+credential.sessionId,
    {headers:{Authorization:'Bearer '+credential.token}});
  expect((await state.json()).answers.nombreCompleto.value).toBe('Ana Actual Demo');
});
test('cancel preserves access; confirmed deletion precedes replacement',async({page})=>{
  await three(page);const credential=await access(page);await page.goto('/');
  await page.getByRole('button',{name:'Comenzar otra prueba'}).click();
  await page.getByRole('button',{name:'Cancelar',exact:true}).click();
  await expect(page.locator('#delete-trigger')).toBeFocused();
  expect((await access(page)).sessionId).toBe(credential.sessionId);
  await page.getByRole('button',{name:'Comenzar otra prueba'}).click();
  await page.getByRole('button',{name:'Sí, borrar mi avance'}).click();
  await expect(page).toHaveURL(/\/preparar$/);
  expect(await page.evaluate(()=>localStorage.getItem('pasoclaro.access.v1'))).toBeNull();
  const old=await page.request.get('http://localhost:8080/api/v1/sessions/'+credential.sessionId,
    {headers:{Authorization:'Bearer '+credential.token}});
  expect(old.status()).toBe(410);
  await page.getByRole('button',{name:'Empezar las preguntas'}).click();
  await expect(page).toHaveURL(/\/responder\/nombreCompleto$/);
  expect((await access(page)).sessionId).not.toBe(credential.sessionId);
});
test('a revoked session cannot return answers after reloading',async({page})=>{
  await three(page);const credential=await access(page);
  const removed=await page.request.delete('http://localhost:8080/api/v1/sessions/'+credential.sessionId,
    {headers:{Authorization:'Bearer '+credential.token}});
  expect(removed.status()).toBe(204);
  await page.reload();
  await expect(page).toHaveURL(/\/avance-no-disponible$/);
  await expect(page.getByRole('heading',{level:1})).toContainText('ya no está disponible');
  expect(await page.evaluate(()=>localStorage.getItem('pasoclaro.access.v1'))).toBeNull();
  await expect(page.getByText('Ana Demo',{exact:true})).not.toBeVisible();
});
test('blocked storage keeps the current session usable with a visible warning',async({page})=>{
  await page.addInitScript(()=>{Storage.prototype.setItem=function(){throw new DOMException('Blocked','SecurityError');};});
  await start(page);
  await expect(page.getByText('El acceso no se puede guardar en este navegador.',{exact:false})).toBeVisible();
  await page.getByLabel('Nombre de prueba',{exact:true}).fill('Ana Demo');
  await page.getByRole('button',{name:'Guardar y continuar'}).click();
  await expect(page).toHaveURL(/\/domicilio$/);
  expect(await page.evaluate(()=>localStorage.length)).toBe(0);
});
test('a simulated expiry response clears access without exposing the saved form',async({page})=>{
  await start(page);
  await page.route('**/api/v1/sessions/*',async route=>{
    if(route.request().method()==='GET')await route.fulfill({status:410,contentType:'application/problem+json',
      body:JSON.stringify({code:'SESSION_EXPIRED',detail:'El tiempo para recuperar este avance terminó.',retryable:false})});
    else await route.continue();
  });
  await page.reload();
  await expect(page).toHaveURL(/\/avance-no-disponible$/);
  expect(await page.evaluate(()=>localStorage.getItem('pasoclaro.access.v1'))).toBeNull();
});
test('simultaneous starts share one credential without replacing it',async({page,context})=>{
  const other=await context.newPage();let creates=0;
  for(const tab of [page,other])tab.on('request',request=>{
    if(request.method()==='POST' && /\/api\/v1\/sessions$/.test(request.url()))creates++;
  });
  await Promise.all([page.goto('/preparar'),other.goto('/preparar')]);
  await Promise.all([page.getByRole('button',{name:'Empezar las preguntas'}).click(),
    other.getByRole('button',{name:'Empezar las preguntas'}).click()]);
  await expect.poll(async()=>await page.evaluate(()=>localStorage.getItem('pasoclaro.access.v1'))).not.toBeNull();
  await expect.poll(()=>creates).toBe(1);
  expect((await access(page)).sessionId).toBe((await access(other)).sessionId);
});
