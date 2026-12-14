package com.pasoclaro.worker.analysis;
/** Safe domain code only: no parser exception, text or filename escapes this boundary. */
public final class DocumentRejectedException extends RuntimeException {
    private final String code;
    public DocumentRejectedException(String code){super(code);this.code=code;}
    public String code(){return code;}
}
