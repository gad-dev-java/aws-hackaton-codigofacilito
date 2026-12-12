import { HttpResponse } from '@angular/common/http';
import { inject, Injectable, OnDestroy } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ExportResource } from './api.models';
import { SessionApi } from './session-api';

function blobText(blob:Blob):Promise<string> {
  if(typeof blob.text==='function') return blob.text();
  return new Promise((resolve,reject)=>{
    const reader=new FileReader();reader.onload=()=>resolve(String(reader.result));reader.onerror=()=>reject(reader.error);
    reader.readAsText(blob);
  });
}
export async function validatePdfResponse(response:HttpResponse<Blob>):Promise<Blob> {
  const blob=response.body;
  const type=(response.headers.get('Content-Type')??blob?.type??'').split(';')[0].trim().toLowerCase();
  if(!blob || type!=='application/pdf' || blob.size<5 || blob.size>2097152
    || await blobText(blob.slice(0,5))!=='%PDF-') throw new Error('No se recibió un PDF válido. Intenta descargarlo otra vez.');
  return blob;
}
@Injectable({providedIn:'root'})
export class PdfDownload implements OnDestroy {
  private readonly api=inject(SessionApi);
  private readonly urls=new Set<string>();
  async download(resource:ExportResource):Promise<void> {
    const blob=await validatePdfResponse(await firstValueFrom(this.api.download(resource.downloadPath)));
    const url=URL.createObjectURL(blob);this.urls.add(url);
    const anchor=document.createElement('a');anchor.href=url;anchor.download='inscripcion-taller-demo-v1.pdf';
    document.body.append(anchor);anchor.click();anchor.remove();
    setTimeout(()=>{URL.revokeObjectURL(url);this.urls.delete(url);},1000);
  }
  ngOnDestroy():void {this.urls.forEach(url=>URL.revokeObjectURL(url));this.urls.clear();}
}
