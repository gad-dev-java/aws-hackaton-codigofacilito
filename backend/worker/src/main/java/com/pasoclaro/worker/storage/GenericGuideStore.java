package com.pasoclaro.worker.storage;
import com.pasoclaro.common.document.ObjectReference;
public interface GenericGuideStore {
    ObjectReference put(String contextHash,byte[] content);
    byte[] read(String contextHash,ObjectReference reference);
    void delete(ObjectReference reference);
}
