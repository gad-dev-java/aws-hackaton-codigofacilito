package com.pasoclaro.worker.storage;
import com.pasoclaro.common.document.ObjectReference;
import java.util.Map;
public interface WorkerObjectStore {
    record Head(String versionId,long sizeBytes,String contentType,Map<String,String> metadata){
        public Head{metadata=Map.copyOf(metadata);}
        @Override public String toString(){return "Head[sizeBytes="+sizeBytes+"]";}
    }
    Head head(ObjectReference reference);
    byte[] readBounded(ObjectReference reference,int maximumBytes);
    default void deleteInputVersion(String key,String versionId){throw new UnsupportedOperationException("No input deletion adapter");}
    void deleteAnalysis(ObjectReference reference);
    ObjectReference writeAnalysis(java.util.UUID session,java.util.UUID document,byte[] content);
}
