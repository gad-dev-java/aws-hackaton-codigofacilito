package com.pasoclaro.common.session;
import java.time.Instant;
import java.util.UUID;
public record RevocationMarker(UUID sessionId,String tokenHash,String accessState,Instant revokedAt,
        long expiresAt,String cleanupState,Instant cleanupNotBefore,long stateVersion) {
    public RevocationMarker {
        if(!"REVOKED".equals(accessState) || revokedAt==null || cleanupNotBefore==null || cleanupNotBefore.isBefore(revokedAt)
                || !java.util.Set.of("REQUESTED","PARTIAL","COMPLETE").contains(cleanupState) || stateVersion<0)
            throw new IllegalArgumentException("Marcador de revocación inválido");
    }
    @Override public String toString(){return "RevocationMarker[id="+sessionId+",cleanup="+cleanupState+"]";}
}
