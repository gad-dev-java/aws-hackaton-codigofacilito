import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, expect, it } from 'vitest';
import { PreparePage } from './prepare-page';
import { SessionFacade } from '../../core/session/session-facade';
beforeEach(()=>{localStorage.clear();TestBed.configureTestingModule({imports:[PreparePage],providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting()]});});
it('offers native input with constraints and public blank fictional template',async()=>{
  const fixture=TestBed.createComponent(PreparePage);fixture.componentInstance.capture.set(true);fixture.detectChanges();
  const input=fixture.nativeElement.querySelector('input[type=file]') as HTMLInputElement;
  expect(input.accept).toBe('.jpg,.jpeg,.png,.pdf');
  expect(input.getAttribute('aria-describedby')).toBe('document-help document-error');
  expect(fixture.nativeElement.querySelector('label[for=document-file]')).not.toBeNull();
  expect(fixture.nativeElement.querySelector('a[download]').getAttribute('href')).toContain('/assets/templates/taller-demo/v1/form.pdf');
  expect(fixture.nativeElement.textContent).toContain('5 MiB');
});
it('associates invalid format with input and preserves selected file for correction',()=>{
  const fixture=TestBed.createComponent(PreparePage);fixture.componentInstance.capture.set(true);fixture.detectChanges();
  const facade=TestBed.inject(SessionFacade),file=new File(['x'],'demo.zip');
  facade.selectFile(file);fixture.detectChanges();
  expect(fixture.nativeElement.querySelector('#document-file').getAttribute('aria-invalid')).toBe('true');
  expect(fixture.nativeElement.querySelector('#document-error').textContent).toContain('JPG');
  expect(facade.selectedFile()).toBe(file);
  expect(Array.from(fixture.nativeElement.querySelectorAll('button')).find((b:any)=>b.textContent.includes('Analizar formulario'))).toHaveProperty('disabled',true);
});
it('renders filename as text and shows an indeterminate indicator without invented percentage',()=>{
  const fixture=TestBed.createComponent(PreparePage);fixture.componentInstance.capture.set(true);fixture.detectChanges();
  const facade=TestBed.inject(SessionFacade);facade.selectFile(new File(['x'],'<b>demo.pdf',{type:'application/pdf'}));
  facade.beginLifecycle();fixture.detectChanges();
  expect(fixture.nativeElement.textContent).toContain('<b>demo.pdf');
  expect(fixture.nativeElement.querySelector('strong b')).toBeNull();
  expect(fixture.nativeElement.querySelector('progress').hasAttribute('value')).toBe(false);
  facade.endLifecycle();
});
