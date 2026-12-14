import {test,expect} from '@playwright/test';
import {harness,uploadPhoto} from './helpers/capture-harness';
test('native file error, keyboard actions and current source remain accessible',async({page})=>{
  const app=await harness(page);await page.goto('/preparar?modo=captura');
  const file=page.getByLabel('Elegir o cambiar archivo',{exact:true});
  await expect(page.getByRole('heading',{level:1})).toBeFocused();
  await file.focus();await expect(file).toBeFocused();
  await expect(file).toHaveAttribute('aria-describedby','document-help document-error');
  await file.setInputFiles({name:'demo.zip',mimeType:'application/zip',buffer:Buffer.from('test')});
  await expect(file).toHaveAttribute('aria-invalid','true');await expect(file).toBeFocused();
  await uploadPhoto(page);await expect(page.getByRole('heading',{level:1})).toBeFocused();
  app.stage('ANALYZING');await expect(page.getByRole('main').getByText('Reconociendo el formulario',{exact:true})).toBeVisible();
  await expect(page.getByRole('heading',{level:1})).toBeFocused();
  app.stage('READY');const proceed=page.getByRole('link',{name:'Empezar a responder',exact:true});
  await expect(proceed).toBeVisible();await proceed.focus();await page.keyboard.press('Enter');
  await expect(page.getByRole('heading',{level:1})).toBeFocused();
  const source=page.locator('summary').filter({hasText:'Ver la instrucción original'});await source.focus();await page.keyboard.press('Space');
  await expect(page.locator('details')).toHaveAttribute('open','');
  await expect(page.locator('details [data-document-id]')).toHaveAttribute('data-document-id',app.snapshot.source.document!.documentId);
  expect(app.errors).toEqual([]);
});
test('capture, processing, sources and recovery fit the viewport at 24px and CSS zoom200',async({page},info)=>{
  const app=await harness(page);await page.goto('/preparar?modo=captura');
  async function matrix(label:string){
    for(const width of [320,390,768,1280]){
      await page.setViewportSize({width,height:950});
      for(const size of [20,22,24]){
        await page.evaluate(px=>document.documentElement.style.setProperty('--text-size',px+'px'),size);
        expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),label+'/'+width+'/'+size).toBe(true);
      }
    }
    await page.setViewportSize({width:1280,height:1000});await page.evaluate(()=>document.documentElement.style.zoom='2');
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),label+'/zoom200').toBe(true);
    await page.screenshot({path:info.outputPath(label+'-zoom200.png'),fullPage:true});
    await page.evaluate(()=>document.documentElement.style.zoom='1');
  }
  await matrix('selector');await uploadPhoto(page);await matrix('processing');
  app.fail('UNREADABLE_DOCUMENT');await expect(page.getByRole('main')).toContainText('La imagen no se lee bien');await matrix('recovery');
  await page.getByRole('button',{name:'Usar el ejemplo',exact:true}).click();await expect(page).toHaveURL(/\/preparar$/);
  await page.getByRole('button',{name:'Continuar mi avance',exact:true}).click();
  await page.getByRole('button',{name:/Continuar donde lo dejé/}).click();
  await expect(page).toHaveURL(/\/responder\/nombreCompleto$/);
  await page.locator('summary').filter({hasText:'Ver la instrucción original'}).click();await matrix('source');
  await page.getByRole('button',{name:'Alto contraste',exact:true}).click();await expect(page.locator('html')).toHaveAttribute('data-contrast','high');
  expect(app.errors).toEqual([]);
});
