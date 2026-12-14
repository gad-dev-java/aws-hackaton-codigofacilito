package com.pasoclaro.common.document;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Builder;
@Builder(toBuilder=true)
public record InputDocument(UUID sessionId,UUID documentId,String templateId,String templateVersion,
        String templateAssetHash,String recognitionProfileHash,String fileName,String contentType,
        long declaredSizeBytes,String uploadKey,Instant uploadExpiresAt,ObjectReference original,
        ObjectReference retainedSource,String dispatch,String copyFingerprint,DocumentStatus status,
        DocumentProblem problem,Instant createdAt,Instant updatedAt,Instant deadlineAt,
        String leaseOwner,Instant leaseUntil,ObjectReference analysis,List<RecognizedSource> recognizedSources,
        String guideContextHash,long expiresAt) {
    public InputDocument { if(recognizedSources!=null)recognizedSources=List.copyOf(recognizedSources); }
    public DocumentSummary summary(){return new DocumentSummary(documentId,status,fileName,contentType,declaredSizeBytes,
            recognizedSources==null?null:1,createdAt,updatedAt,problem);}
    @Override public String toString(){return "InputDocument[id="+documentId+",status="+status+"]";}
}
