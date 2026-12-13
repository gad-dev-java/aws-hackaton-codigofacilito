import { test, expect } from '@playwright/test';
test('keyboard, native controls, raw paste and focus',async({page})=>{
  const tab='Tab';
  await page.goto('/');
  await expect(page.getByRole('heading',{level:1})).toBeFocused();
  await page.locator('body').evaluate(body=>{body.tabIndex=-1;body.focus();});
  await page.keyboard.press(tab);
  await expect(page.getByRole('link',{name:'Ir al contenido'})).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('#contenido')).toBeFocused();
  await page.getByRole('link',{name:'Comenzar el ejemplo'}).focus();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/preparar$/);
  await expect(page.getByRole('heading',{level:1})).toBeFocused();
  await page.getByRole('button',{name:'Empezar las preguntas'}).focus();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/responder\/nombreCompleto$/);
  await expect(page.getByRole('heading',{level:1})).toBeFocused();
  await page.keyboard.press(tab);
  await expect(page.locator('#answer-text')).toBeFocused();
  await page.keyboard.type('Ana Demo');
  const allowed=await page.locator('#answer-text').evaluate(element=>{
    const data=new DataTransfer();data.setData('text/plain','Ana\nDemo');
    return element.dispatchEvent(new ClipboardEvent('paste',{clipboardData:data,bubbles:true,cancelable:true}));
  });
  expect(allowed).toBe(false);
  await expect(page.locator('#answer-text')).toHaveValue('Ana Demo');
  await expect(page.locator('#answer-validation')).toContainText('una sola línea');
  await page.keyboard.press(tab);
  await expect(page.getByRole('button',{name:'Guardar y continuar'})).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading',{level:1})).toContainText('dirección de prueba');
  await expect(page.getByRole('heading',{level:1})).toBeFocused();
});
test('responsive matrix, three text sizes and 200 percent CSS zoom',async({page},info)=>{
  await page.goto('/');
  for(const width of [320,390,768,1280]) {
    await page.setViewportSize({width,height:900});
    for(const text of [20,22,24]) {
      await page.evaluate(size=>document.documentElement.style.setProperty('--text-size',size+'px'),text);
      expect(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1),'home '+width+'/'+text).toBe(false);
    }
  }
  await page.getByRole('link',{name:'Comenzar el ejemplo'}).click();
  await page.getByRole('button',{name:'Empezar las preguntas'}).click();
  await expect(page).toHaveURL(/\/responder\/nombreCompleto$/);
  for(const width of [320,390,768,1280]) {
    await page.setViewportSize({width,height:900});
    for(const text of [20,22,24]) {
      await page.evaluate(size=>document.documentElement.style.setProperty('--text-size',size+'px'),text);
      expect(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1),'question '+width+'/'+text).toBe(false);
    }
  }
  await page.getByRole('button',{name:'Alto contraste'}).click();
  await expect(page.locator('html')).toHaveAttribute('data-contrast','high');
  await page.screenshot({path:info.outputPath('pregunta-contraste.png'),fullPage:true});
  await page.setViewportSize({width:1280,height:1000});
  await page.evaluate(()=>document.documentElement.style.zoom='2');
  expect(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1)).toBe(false);
  await page.screenshot({path:info.outputPath('pregunta-zoom-css-200.png'),fullPage:true});
});
