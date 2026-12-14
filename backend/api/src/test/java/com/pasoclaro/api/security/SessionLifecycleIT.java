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
@org.springframework.test.context.ContextConfiguration(initializers=LocalTestDatabase.class)
class SessionLifecycleIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired ExportService exports;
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
        objects.put("exports/"+id+"/test.pdf","%PDF-second-version".getBytes(),"application/pdf");
        doReturn(false).when(objects).deleteVersions(eq("exports/"+id+"/"),any(Instant.class));
        String route="/api/v1/sessions/"+id,token="Bearer "+created.accessToken();
        mvc.perform(delete(route).header("Authorization",token)).andExpect(status().isNoContent()).andExpect(content().string(""));
        assertThat(repository.raw(id).keySet()).containsExactlyInAnyOrder("PK","SK","sessionId","tokenHash",
                "accessState","revokedAt","expiresAt","cleanupState","cleanupNotBefore","stateVersion");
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
        assertThat(repository.raw(id).get("cleanupState").s()).isEqualTo("PARTIAL");
        when(clock.instant()).thenReturn(start.plusSeconds(110));
        mvc.perform(delete(route).header("Authorization",token)).andExpect(status().isNoContent());
        assertThat(repository.raw(id).get("cleanupState").s()).isEqualTo("COMPLETE");
        assertThat(objects.latest("exports/"+id+"/test.pdf")).isEmpty();
        assertThatThrownBy(()->repository.active(id)).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status()).isEqualTo(410));
        when(clock.instant()).thenReturn(start.plusSeconds(86400));
        mvc.perform(delete(route).header("Authorization",token)).andExpect(status().isGone());
    }
    @Test void revocationWinsOverAnExportAlreadyUploadedAndAConcurrentSave() throws Exception {
        var id=sessions.create().session().sessionId();
        String[][] fields={{"nombreCompleto","Ana Demo"},{"domicilio","Calle Demo 123"},{"distrito","sur"},
                {"taller","manualidades"},{"turno","manana"}};
        long revision=0;
        for(var field:fields) answers.save(id,field[0],new Save(field[1],true,revision++),UUID.randomUUID().toString());
        var uploaded=new java.util.concurrent.CountDownLatch(1);
        var release=new java.util.concurrent.CountDownLatch(1);
        doAnswer(invocation->{
            var stored=invocation.callRealMethod();
            if(((String)invocation.getArgument(0)).startsWith("exports/"+id+"/")) {
                uploaded.countDown();
                assertThat(release.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            }
            return stored;
        }).when(objects).put(anyString(),any(byte[].class),anyString());
        try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var export=pool.submit(()->{
                try {exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());return 200;}
                catch(ApiException e){return e.status();}
            });
            assertThat(uploaded.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var write=pool.submit(()->{
                try {answers.save(id,"taller",new Save("lectura-escritura",true,5L),UUID.randomUUID().toString());return 200;}
                catch(ApiException e){return e.status();}
            });
            lifecycle.delete(id);release.countDown();
            assertThat(export.get(10,java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(410);
            assertThat(write.get(10,java.util.concurrent.TimeUnit.SECONDS)).isIn(200,410);
            assertThat(repository.raw(id)).doesNotContainKeys("answers","export","guide");
        } finally {release.countDown();}
    }
}
