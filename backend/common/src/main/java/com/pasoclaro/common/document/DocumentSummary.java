package com.pasoclaro.common.document;
import java.time.Instant;
import java.util.UUID;
public record DocumentSummary(UUID documentId,DocumentStatus status,String fileName,
        String contentType,long fileSizeBytes,Integer pageCount,Instant createdAt,
        Instant updatedAt,DocumentProblem problem) {
    @Override public String toString(){return "DocumentSummary[id="+documentId+",status="+status+"]";}
}
