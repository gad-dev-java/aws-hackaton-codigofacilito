package com.pasoclaro.common.session;

import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonInclude;

public record IdempotentIntent(
        UUID idempotencyKey, String requestHash, String status, String leaseOwner,
        long leaseUntil, int responseStatus, String body,
        boolean generationReserved, long expiresAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) DocumentOperation documentOperation) {
    public IdempotentIntent(UUID key,String hash,String status,String owner,long until,int responseStatus,
            String body,boolean reserved,long expiresAt) {
        this(key,hash,status,owner,until,responseStatus,body,reserved,expiresAt,null);
    }
    public record DocumentOperation(UUID documentId,boolean analysisReserved,String copyFingerprint) {
        @Override public String toString(){return "DocumentOperation[id="+documentId+"]";}
    }
    @Override public String toString() {
        return "IdempotentIntent[id=" + idempotencyKey + ",status=" + status + "]";
    }
}
