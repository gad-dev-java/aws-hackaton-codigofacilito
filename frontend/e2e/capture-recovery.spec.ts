import { test, expect } from '@playwright/test';
import path from 'node:path';
import { harness, uploadPhoto } from './helpers/capture-harness';
const photo=path.resolve(__dirname,'../../tests/fixtures/documents/P05-foto-celular.jpg');
test('invalid file, unreadable photo and explicit example preserve the selected file',async({page})=>{
  const app=await harness(page);await page.goto('/preparar?modo=captura');
  await page.locator('#document-file').setInputFiles({name:'demo.zip',mimeType:'application/zip',buffer:Buffer.from('test')});
  await expect(page.locator('#document-error')).toContainText('JPG');
  await expect(page.getByRole('button',{name:'Analizar formulario',exact:true})).toBeDisabled();expect(app.uploads).toBe(0);
  await uploadPhoto(page);app.fail('UNREADABLE_DOCUMENT');
  await expect(page.getByRole('main')).toContainText('La imagen no se lee bien');
  await expect(page.getByRole('button',{name:'Reintentar análisis',exact:true})).toHaveCount(0);
  await page.getByRole('button',{name:'Usar el ejemplo',exact:true}).click();await expect(page).toHaveURL(/\/preparar$/);
  await expect(page.getByRole('heading',{level:1})).toBeFocused();expect(app.snapshot.source.mode).toBe('EXAMPLE');
  await page.getByRole('button',{name:'Subir el formulario',exact:true}).click();
  await expect(page.getByRole('main')).toContainText('P05-foto-celular.jpg');expect(app.errors).toEqual([]);
});
test('uncertain retry reuses one key and destination, then requires explicit continuation',async({page})=>{
  const app=await harness(page);await page.goto('/preparar?modo=captura');await uploadPhoto(page);
  app.fail();await expect(page.getByRole('button',{name:'Reintentar análisis',exact:true})).toBeVisible();
  app.retryFault('NETWORK');await page.getByRole('button',{name:'Reintentar análisis',exact:true}).click();
  await expect(page.locator('#operation-error')).toBeFocused();await expect(page.getByRole('button',{name:'Reintentar confirmación',exact:true})).toBeVisible();
  await page.getByRole('button',{name:'Reintentar confirmación',exact:true}).click();
  await expect.poll(()=>app.retries.length).toBe(2);expect(app.retries[1]).toEqual(app.retries[0]);expect(app.uploads).toBe(1);
  app.stage('READY');await expect(page.getByRole('main').getByText('Tu formulario está listo',{exact:true})).toBeVisible();
  await expect(page).toHaveURL(/\/procesando$/);await page.getByRole('link',{name:'Empezar a responder',exact:true}).click();
  await expect(page.getByRole('heading',{level:1})).toBeFocused();expect(app.errors).toEqual([]);
});
test('recoverable service failure retains intent and gives one explicit retry action',async({page})=>{
  const app=await harness(page);await page.goto('/preparar?modo=captura');await uploadPhoto(page);app.fail();
  await expect(page.getByRole('button',{name:'Reintentar análisis',exact:true})).toBeVisible();
  app.retryFault('SERVICE');await page.getByRole('button',{name:'Reintentar análisis',exact:true}).click();
  await expect(page.locator('#operation-error')).toBeFocused();
  await expect(page.getByRole('button',{name:'Reintentar análisis',exact:true})).toBeDisabled();
  await page.getByRole('button',{name:'Reintentar confirmación',exact:true}).click();
  await expect.poll(()=>app.retries.length).toBe(2);expect(app.retries[1]).toEqual(app.retries[0]);
  expect(app.snapshot.revision).toBe(0);expect(app.errors).toEqual([]);
});
test('expired signature does not POST and another analysis requires an explicit click',async({page})=>{
  const app=await harness(page);await page.goto('/preparar?modo=captura');app.expireAuthorization();
  await page.locator('#document-file').setInputFiles(photo);await page.getByRole('button',{name:'Analizar formulario',exact:true}).click();
  await expect(page.locator('#operation-error')).toContainText('La autorización venció');await expect(page.locator('#operation-error')).toBeFocused();
  expect(app.s3Posts).toBe(0);expect(app.uploads).toBe(1);
  await page.getByRole('button',{name:'Analizar formulario',exact:true}).click();
  await expect(page).toHaveURL(/\/procesando$/);expect(app.uploads).toBe(2);expect(app.s3Posts).toBe(1);expect(app.errors).toEqual([]);
});
test('document conflict reads current state without silently replacing the other capture',async({page})=>{
  const app=await harness(page);await page.goto('/preparar?modo=captura');await uploadPhoto(page);app.fail();
  await expect(page.getByRole('button',{name:'Reintentar análisis',exact:true})).toBeVisible();
  app.retryFault('CONFLICT');await page.getByRole('button',{name:'Reintentar análisis',exact:true}).click();
  await expect(page.locator('#operation-error')).toContainText('Otra captura está activa');
  expect(app.snapshot.source.document!.documentId).toBe('55555555-5555-4555-8555-555555555555');
  expect(app.retries).toHaveLength(1);await page.getByRole('link',{name:'Cambiar archivo',exact:true}).click();
  await expect(page.getByRole('main')).toContainText('P05-foto-celular.jpg');expect(app.errors).toEqual([]);
});
test('120 seconds stops automatic polling and manual consultation does not repeat upload',async({page})=>{
  const app=await harness(page);await page.clock.install();await page.goto('/preparar?modo=captura');await uploadPhoto(page);
  await expect.poll(()=>app.reads).toBeGreaterThanOrEqual(2);
  await expect(page.getByRole('button',{name:'Consultar de nuevo',exact:true})).toBeEnabled();
  await page.clock.fastForward(120001);
  await expect(page.getByRole('main')).toContainText('Aún no hemos confirmado el resultado');
  expect(app.uploads).toBe(1);expect(app.s3Posts).toBe(1);
  await page.getByRole('button',{name:'Consultar de nuevo',exact:true}).click();
  expect(app.uploads).toBe(1);expect(app.s3Posts).toBe(1);expect(app.errors).toEqual([]);
});
