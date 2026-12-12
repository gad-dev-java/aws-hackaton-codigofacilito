package com.pasoclaro.common.session;

import java.util.UUID;

public record IdempotentIntent(
        UUID idempotencyKey, String requestHash, String status, String leaseOwner,
        long leaseUntil, int responseStatus, String body,
        boolean generationReserved, long expiresAt) {
    @Override public String toString() {
        return "IdempotentIntent[id=" + idempotencyKey + ",status=" + status + "]";
    }
}
