import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import initial from '../../../../../contracts/examples/session-initial.json';
import { UploadAuthorized } from '../api/api.models';
import { UPLOAD_URL } from '../api/runtime-config';
import { DocumentUpload, describeFile } from './document-upload';
const endpoint='https://fixture.s3.us-east-2.amazonaws.com/';
function grant():UploadAuthorized {
  const documentId='22222222-2222-4222-8222-222222222222';
  return {documentId,session:initial as UploadAuthorized['session'],upload:{method:'POST',url:endpoint,
    fields:{key:'uploads/'+initial.sessionId+'/'+documentId+'/original.pdf','Content-Type':'application/pdf',policy:'FICTIONAL', 'x-amz-signature':'FICTIONAL'},
    expiresAt:new Date(Date.now()+60000).toISOString(),fileSizeBytes:3,maxFileSizeBytes:5242880,successStatus:204}};
}
beforeEach(()=>TestBed.configureTestingModule({providers:[{provide:UPLOAD_URL,useValue:endpoint}]}));
afterEach(()=>vi.unstubAllGlobals());
it('sends multipart fields and file last without API authorization, cookies or redirects',async()=>{
  const fetch=vi.fn().mockResolvedValue({status:204});vi.stubGlobal('fetch',fetch);
  const file=new File(['pdf'],'demo.pdf',{type:'application/pdf'});
  await TestBed.inject(DocumentUpload).send(grant(),file);
  const [url,options]=fetch.mock.calls[0];
  expect(url).toBe(endpoint);expect(options.credentials).toBe('omit');expect(options.redirect).toBe('error');
  expect(options.headers).toBeUndefined();
  const fields=Array.from((options.body as FormData).entries());
  expect(fields.at(-1)?.[0]).toBe('file');expect(fields.some(([key])=>key.toLowerCase()==='authorization')).toBe(false);
});
it('rejects wrong endpoint, expired authorization, different key and size before network',async()=>{
  const fetch=vi.fn();vi.stubGlobal('fetch',fetch);
  const file=new File(['pdf'],'demo.pdf',{type:'application/pdf'});
  for(const change of [{url:'https://evil.test/'},{expiresAt:new Date(Date.now()-1).toISOString()},
    {fields:{...grant().upload.fields,key:'uploads/another/file.pdf'}},{fileSizeBytes:4}]){
    const value=grant();value.upload={...value.upload,...change};
    await expect(TestBed.inject(DocumentUpload).send(value,file)).rejects.toThrow();
  }
  expect(fetch).not.toHaveBeenCalled();
});
it('validates formats, Unicode codepoints, controls and size while preserving File in memory',()=>{
  expect(describeFile(new File(['x'],'😀'.repeat(116)+'.pdf',{type:'application/pdf'}),null).contentType).toBe('application/pdf');
  for(const file of [new File([],'demo.pdf'),new File(['x'],'demo.txt'),new File(['x'],'bad\n.pdf'),
    new File(['x'],'demo.pdf',{type:'image/png'}),new File([new Uint8Array(5242881)],'demo.pdf')]){
    expect(()=>describeFile(file,null)).toThrow();
  }
  expect(describeFile(new File(['x'],'demo.jpeg',{type:'image/jpeg'}),null).contentType).toBe('image/jpeg');
});
