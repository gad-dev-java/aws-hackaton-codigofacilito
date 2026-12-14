package com.pasoclaro.api.application;

import com.pasoclaro.api.persistence.DynamoSessionRepository;
import com.pasoclaro.api.storage.ObjectHashes;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.common.session.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class IntentSupport {
    private final DynamoSessionRepository repository;
    private final JsonMapper json;
    public IntentSupport(DynamoSessionRepository repository,JsonMapper json) { this.repository=repository;this.json=json; }
    public record Reply(int status,String body,boolean replayed) {
        @Override public String toString(){return "Reply[status="+status+",replayed="+replayed+"]";}
    }
    public UUID key(String raw) {
        try {
            UUID key=UUID.fromString(raw);
            if(!key.toString().equalsIgnoreCase(raw)) throw new IllegalArgumentException();
            return key;
        } catch(Exception e) { throw ApiException.of(400,"INVALID_IDEMPOTENCY_KEY","Se requiere una clave válida para confirmar."); }
    }
    public String hash(String method,String route,Object body) {
        return ObjectHashes.sha256((method+"\n"+route+"\n"+json.writeValueAsString(body)).getBytes(StandardCharsets.UTF_8));
    }
    public Optional<IdempotentIntent> existing(Session session,UUID key,String hash) {
        // Callers obtained active(session) immediately before this read: authorize before replay.
        var existing=repository.intent(session.sessionId(),key);
        existing.ifPresent(intent -> {
            if(!hash.equals(intent.requestHash())) throw ApiException.of(409,"IDEMPOTENCY_KEY_REUSED",
                    "Esta confirmación corresponde a otra operación. Revisa el avance.");
        });
        return existing;
    }
    public Reply completed(IdempotentIntent intent) {
        if(!"COMPLETED".equals(intent.status())) throw pending();
        return new Reply(intent.responseStatus(),intent.body(),true);
    }
    public ApiException pending() {
        return new ApiException(409,"IDEMPOTENCY_IN_PROGRESS","La confirmación anterior sigue en proceso. Espera y vuelve a intentarlo.",
                true,null,null,null);
    }
    public IdempotentIntent success(UUID key,String hash,int status,Object body,long expiry,boolean reserved) {
        return new IdempotentIntent(key,hash,"COMPLETED",null,0,status,json.writeValueAsString(body),reserved,expiry);
    }
    public Reply reply(IdempotentIntent intent) { return new Reply(intent.responseStatus(),intent.body(),false); }
}
