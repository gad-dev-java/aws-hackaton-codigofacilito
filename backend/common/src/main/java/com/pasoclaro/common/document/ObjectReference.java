package com.pasoclaro.common.document;
import com.fasterxml.jackson.annotation.JsonInclude;
public record ObjectReference(String key,String versionId,@JsonInclude(JsonInclude.Include.NON_NULL) String sha256,long sizeBytes) {
    public ObjectReference {
        if(key==null || key.startsWith("/") || key.contains("..") || key.contains("//") || versionId==null || versionId.isBlank() || "null".equals(versionId) || sizeBytes<0)
            throw new IllegalArgumentException("Referencia privada inválida");
    }
    @Override public String toString(){return "ObjectReference[bytes="+sizeBytes+"]";}
}
