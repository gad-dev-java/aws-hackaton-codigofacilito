package com.pasoclaro.common.form;
import com.pasoclaro.common.document.ObjectReference;
import java.util.List;
/** Shared generic cache metadata; lease uses epoch seconds, with no session TTL. */
public record GenericGuideCache(String contextHash,String status,String leaseOwner,Long leaseUntil,
        ObjectReference objectReference,List<String> sourceInstructionIds,String modelId,String promptVersion,ModelUsage modelUsage){
    public GenericGuideCache{sourceInstructionIds=List.copyOf(sourceInstructionIds);}
    public record ModelUsage(int inputTokens,int outputTokens,int totalTokens){}
    @Override public String toString(){return "GenericGuideCache[status="+status+",context="+contextHash+"]";}
}
