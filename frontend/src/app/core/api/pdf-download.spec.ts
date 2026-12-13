import { HttpHeaders, HttpResponse } from '@angular/common/http';
import { describe, it, expect } from 'vitest';
import { validatePdfResponse } from './pdf-download';

describe('authenticated PDF response', () => {
  it('accepts PDF bytes and rejects HTML/oversized bodies', async () => {
    const response = new HttpResponse({body:new Blob(['%PDF-1.7\n'],{type:'application/pdf'}),
      headers:new HttpHeaders({'Content-Type':'application/pdf'})});
    expect((await validatePdfResponse(response)).size).toBe(9);
    await expect(validatePdfResponse(new HttpResponse({body:new Blob(['<html>error</html>'],{type:'text/html'})})))
      .rejects.toThrow();
    await expect(validatePdfResponse(new HttpResponse({body:new Blob([new Uint8Array(2097153)],{type:'application/pdf'})})))
      .rejects.toThrow();
  });
});
