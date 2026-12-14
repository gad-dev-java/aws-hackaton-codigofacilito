package com.pasoclaro.common.form;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

public record PreparedGuide(
        String templateVersion, String status, String origin, UUID documentId, List<Item> items) {
    public PreparedGuide { items = List.copyOf(items); }
    public record Item(String fieldId, String explanation, Source source) {}
    public record Source(String instructionId, String text, int pageNumber, UUID documentId) {}
    public record Reference(
            String status, String origin, String objectKey, String versionId,
            String sha256, UUID documentId,
            @JsonInclude(JsonInclude.Include.NON_NULL) String contextHash) {
        public Reference(String status,String origin,String objectKey,String versionId,String sha256,UUID documentId){
            this(status,origin,objectKey,versionId,sha256,documentId,null);
        }
    }
}
