package com.pasoclaro.api.application;

import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.DocumentRequests;
import com.pasoclaro.api.web.dto.SessionRequests.Save;
import com.pasoclaro.common.document.DocumentStatus;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.api.persistence.DynamoValues.value;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@AutoConfigureMockMvc
@ContextConfiguration(initializers=LocalTestDatabase.class)
class AuthorizeUploadIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired DocumentService uploads;
    @Autowired DocumentRepository documents;
    @Autowired DynamoSessionRepository repo;
    @Autowired DemoControlRepository controls;
    @Autowired DynamoDbClient db;
    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @MockitoBean Clock clock;
    private final Instant now=Instant.parse("2026-12-13T12:00:00Z");
    @BeforeEach void fixedTime(){when(clock.instant()).thenReturn(now);when(clock.getZone()).thenReturn(ZoneOffset.UTC);}
    private DocumentRequests.Upload request(UUID expected){return new DocumentRequests.Upload("taller.pdf","application/pdf",1234L,expected);}
    private UUID document(IntentSupport.Reply reply){return UUID.fromString(json.readTree(reply.body()).get("documentId").asText());}
    private void code(Runnable action,String code){assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo(code));}

    @Test void atomicUploadPreservesAnswersAndReplayDoesNotRenewSignatureOrQuota() {
        var id=sessions.create().session().sessionId();
        answers.save(id,"nombreCompleto",new Save("Ana Demo",true,0L),UUID.randomUUID().toString());
        var before=repo.active(id);long global=controls.current().analysisAttempts();
        String key=UUID.randomUUID().toString();var input=request(null);
        var first=uploads.authorize(id,input,key);var docId=document(first);var after=repo.active(id);
        var doc=documents.get(id,docId).orElseThrow();
        assertThat(first.status()).isEqualTo(201);
        assertThat(doc.status()).isEqualTo(DocumentStatus.AWAITING_UPLOAD);
        assertThat(doc.original()).isNull();
        assertThat(doc.uploadKey()).isEqualTo("uploads/"+id+"/"+docId+"/original.pdf");
        assertThat(doc.templateAssetHash()).hasSize(64);
        assertThat(doc.recognitionProfileHash()).hasSize(64);
        assertThat(doc.deadlineAt()).isEqualTo(now.plusSeconds(300));
        assertThat(after.answers()).isEqualTo(before.answers());
        assertThat(after.revision()).isEqualTo(before.revision());
        assertThat(after.expiresAt()).isEqualTo(before.expiresAt());
        assertThat(after.stateVersionValue()).isEqualTo(before.stateVersionValue()+1);
        assertThat(after.usage().documentCount()).isEqualTo(1);
        assertThat(after.usage().confirmedWrites()).isEqualTo(1);
        assertThat(after.guideReady()).isFalse();
        assertThat(controls.current().analysisAttempts()).isEqualTo(global+1);
        when(clock.instant()).thenReturn(now.plusSeconds(61));
        var replay=uploads.authorize(id,input,key);
        assertThat(replay.replayed()).isTrue();assertThat(replay.body()).isEqualTo(first.body());
        assertThat(controls.current().analysisAttempts()).isEqualTo(global+1);
        assertThat(repo.active(id).stateVersion()).isEqualTo(after.stateVersion());
        var intent=repo.intent(id,UUID.fromString(key)).orElseThrow();
        assertThat(intent.documentOperation().analysisReserved()).isTrue();
        assertThat(intent.documentOperation().documentId()).isEqualTo(docId);
        code(()->uploads.authorize(id,request(docId),key),"IDEMPOTENCY_KEY_REUSED");
        code(()->uploads.authorize(id,input,UUID.randomUUID().toString()),"DOCUMENT_CONFLICT");
        assertThat(controls.current().analysisAttempts()).isEqualTo(global+1);
    }

    @Test void onlyThreeNewAttemptsAndLastGlobalReservationIsAtomic() throws Exception {
        UUID id=sessions.create("UPLOAD").session().sessionId();String originalKey=UUID.randomUUID().toString();
        var original=uploads.authorize(id,request(null),originalKey);UUID active=document(original);
        for(int i=1;i<3;i++)active=document(uploads.authorize(id,request(active),UUID.randomUUID().toString()));
        UUID last=active;
        code(()->uploads.authorize(id,request(last),UUID.randomUUID().toString()),"RATE_LIMITED");
        assertThat(uploads.authorize(id,request(null),originalKey).body()).isEqualTo(original.body());
        assertThat(repo.active(id).usage().documentCount()).isEqualTo(3);
        var a=sessions.create("UPLOAD").session().sessionId();var b=sessions.create("UPLOAD").session().sessionId();
        var control=Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"));
        long accumulated=controls.current().analysisAttempts();
        db.updateItem(x->x.tableName(repo.tableName()).key(control).updateExpression("SET analysisAttempts=:n")
                .expressionAttributeValues(Map.of(":n",value(299))));
        try(var pool=Executors.newFixedThreadPool(2)){
            var start=new CountDownLatch(1);
            var jobs=new ArrayList<Future<Boolean>>();
            for(UUID session:List.of(a,b))jobs.add(pool.submit(()->{start.await();try{uploads.authorize(session,request(null),UUID.randomUUID().toString());return true;}catch(ApiException e){assertThat(e.code()).isEqualTo("RATE_LIMITED");return false;}}));
            start.countDown();
            assertThat(List.of(jobs.get(0).get(),jobs.get(1).get())).containsExactlyInAnyOrder(true,false);
            assertThat(controls.current().analysisAttempts()).isEqualTo(300);
            assertThat(repo.active(a).usage().documentCount()+repo.active(b).usage().documentCount()).isEqualTo(1);
        }finally{
            // Restore only the isolated test fixture, never the demo's accumulated counter.
            db.updateItem(x->x.tableName(repo.tableName()).key(control).updateExpression("SET analysisAttempts=:n")
                .expressionAttributeValues(Map.of(":n",value(accumulated+1))));
        }
    }

    @Test void httpRequiresOwnerBeforeReplayAndGetDoesNotExposePrivateReferences() throws Exception {
        var created=sessions.create("UPLOAD");UUID id=created.session().sessionId();
        String path="/api/v1/sessions/"+id,token="Bearer "+created.accessToken(),key=UUID.randomUUID().toString();
        String body=json.writeValueAsString(request(null));long count=controls.current().analysisAttempts();
        mvc.perform(post(path+"/upload").contentType("application/json").content(body).header("Idempotency-Key",key))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(path+"/upload").contentType("application/json").content(body)
            .header("Authorization","Bearer "+sessions.create().accessToken()).header("Idempotency-Key",key))
            .andExpect(status().isNotFound());
        assertThat(controls.current().analysisAttempts()).isEqualTo(count);
        String reply=mvc.perform(post(path+"/upload").contentType("application/json").content(body)
            .header("Authorization",token).header("Idempotency-Key",key)).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(reply).get("upload").get("fields").get("key").asText()).startsWith("uploads/"+id+"/");
        String snapshot=mvc.perform(get(path).header("Authorization",token)).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PREPARING")).andExpect(jsonPath("$.guide.items").isEmpty())
            .andExpect(jsonPath("$.progress.currentStep").value("PREPARATION")).andReturn().getResponse().getContentAsString();
        assertThat(snapshot).doesNotContain("uploads/","policy","x-amz-signature","recognitionProfileHash","tokenHash");
        String invalid=body.substring(0,body.length()-1)+",\"extra\":true}";
        mvc.perform(post(path+"/upload").contentType("application/json").content(invalid)
            .header("Authorization",token).header("Idempotency-Key",UUID.randomUUID())).andExpect(status().isBadRequest());
        when(clock.instant()).thenReturn(now.plusSeconds(86401));
        mvc.perform(post(path+"/upload").contentType("application/json").content(body)
            .header("Authorization",token).header("Idempotency-Key",key)).andExpect(status().isGone());
        assertThat(controls.current().analysisAttempts()).isEqualTo(count+1);
    }
}
