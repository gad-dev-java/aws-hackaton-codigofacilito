package com.pasoclaro.api.security;

import com.pasoclaro.api.application.*;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.PrivateObjectStore;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.SessionRequests.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.*;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@AutoConfigureMockMvc
class SessionLifecycleIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired SessionLifecycleService lifecycle;
    @Autowired DynamoSessionRepository repository;
    @Autowired MockMvc mvc;
    @MockitoBean Clock clock;
    @MockitoSpyBean PrivateObjectStore objects;
    private final Instant start=Instant.parse("2026-12-12T22:00:00Z");
    @BeforeEach void fixedTime() {when(clock.instant()).thenReturn(start);when(clock.getZone()).thenReturn(ZoneOffset.UTC);}
    @Test void expiryIsLogicalAndWrongTokenDoesNotRevealExpiry() throws Exception {
        var created=sessions.create();UUID id=created.session().sessionId();
        when(clock.instant()).thenReturn(start.plusSeconds(86400));
        mvc.perform(get("/api/v1/sessions/"+id).header("Authorization","Bearer "+created.accessToken()))
                .andExpect(status().isGone()).andExpect(jsonPath("$.code").value("SESSION_EXPIRED"))
                .andExpect(jsonPath("$.answers").doesNotExist());
        mvc.perform(get("/api/v1/sessions/"+id).header("Authorization","Bearer "+"A".repeat(43)))
                .andExpect(status().isNotFound());
        assertThat(repository.raw(id)).isNotEmpty(); // TTL has not physically removed the row.
    }
    @Test void deleteErasesAnswersBefore204AndRetriesCleanupWithoutRestoringAccess() throws Exception {
        var created=sessions.create();UUID id=created.session().sessionId();
        answers.save(id,"nombreCompleto",new Save("Ana Demo",true,0L),UUID.randomUUID().toString());
        objects.put("exports/"+id+"/test.pdf","%PDF-test".getBytes(),"application/pdf");
        doReturn(false).when(objects).deleteVersions(eq("exports/"+id+"/"),any(Instant.class));
        String route="/api/v1/sessions/"+id,token="Bearer "+created.accessToken();
        mvc.perform(delete(route).header("Authorization",token)).andExpect(status().isNoContent()).andExpect(content().string(""));
        assertThat(repository.raw(id).keySet()).containsExactlyInAnyOrder("PK","SK","sessionId","tokenHash",
                "accessState","revokedAt","expiresAt","cleanupState");
        assertThat(repository.raw(id).get("cleanupState").s()).isEqualTo("PARTIAL");
        mvc.perform(get(route).header("Authorization",token)).andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("SESSION_REVOKED")).andExpect(jsonPath("$.answers").doesNotExist());
        mvc.perform(patch(route+"/answers/nombreCompleto").header("Authorization",token)
                .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
                .content("{\"value\":\"Otra Demo\",\"confirmed\":true,\"expectedRevision\":1}")).andExpect(status().isGone());
        mvc.perform(get(route+"/exports/"+UUID.randomUUID()+"/content").header("Authorization",token)).andExpect(status().isGone());
        doCallRealMethod().when(objects).deleteVersions(eq("exports/"+id+"/"),any(Instant.class));
        when(clock.instant()).thenReturn(start.plusSeconds(36));
        mvc.perform(delete(route).header("Authorization",token)).andExpect(status().isNoContent());
        assertThat(repository.raw(id).get("cleanupState").s()).isEqualTo("COMPLETE");
        assertThatThrownBy(()->repository.active(id)).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status()).isEqualTo(410));
        when(clock.instant()).thenReturn(start.plusSeconds(86400));
        mvc.perform(delete(route).header("Authorization",token)).andExpect(status().isGone());
    }
}
