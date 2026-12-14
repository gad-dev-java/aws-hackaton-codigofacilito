package com.pasoclaro.api.persistence;

import com.pasoclaro.api.application.*;
import com.pasoclaro.api.web.*;
import com.pasoclaro.api.web.dto.SessionRequests.*;
import com.pasoclaro.api.storage.PrivateObjectStore;
import com.pasoclaro.common.session.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@org.springframework.test.context.ContextConfiguration(initializers=LocalTestDatabase.class)
class SessionTransactionsIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired ExportService exports;
    @Autowired DynamoSessionRepository repository;
    @Autowired IntentSupport intents;
    @Autowired software.amazon.awssdk.services.dynamodb.DynamoDbClient rawClient;
    @MockitoSpyBean PrivateObjectStore objects;
    @Test void simultaneousRevisionHasOneEffectAndReplayWinsBeforeCas() throws Exception {
        UUID id=sessions.create().session().sessionId();
        UUID first=UUID.randomUUID(),second=UUID.randomUUID();
        var start=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var a=pool.submit(()->{start.await();return save(id,"Ana Demo",first);});
            var b=pool.submit(()->{start.await();return save(id,"Otra Demo",second);});
            start.countDown();
            var results=List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
            assertThat(results).containsExactlyInAnyOrder(200,409);
        }
        var actual=repository.active(id);
        assertThat(actual.revision()).isEqualTo(1);
        assertThat(actual.usage().confirmedWrites()).isEqualTo(1);
        var key=actual.answers().get("nombreCompleto").value().equals("Ana Demo")?first:second;
        String value=actual.answers().get("nombreCompleto").value();
        assertThat(answers.save(id,"nombreCompleto",new Save(value,true,0L),key.toString()).replayed()).isTrue();
        assertThatThrownBy(()->answers.save(id,"nombreCompleto",new Save("Diferente Demo",true,0L),key.toString()))
                .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo("IDEMPOTENCY_KEY_REUSED"));
    }
    private int save(UUID id,String name,UUID key) {
        try {return answers.save(id,"nombreCompleto",new Save(name,true,0L),key.toString()).status();}
        catch(ApiException e) {return e.status();}
    }
    private UUID filled() {
        UUID id=sessions.create().session().sessionId();
        String[][] fields={{"nombreCompleto","Ana Demo"},{"domicilio","Calle Demo 123"},{"distrito","norte"},
                {"taller","manualidades"},{"turno","manana"}};
        long revision=0;
        for(var field:fields) answers.save(id,field[0],new Save(field[1],true,revision++),UUID.randomUUID().toString());
        return id;
    }
    @Test void staleExportCannotPublishAfterAnswerChangesAndCounterIsPreserved() throws Exception {
        UUID id=filled();
        var uploaded=new CountDownLatch(1);var resume=new CountDownLatch(1);var once=new AtomicBoolean();
        doAnswer(invocation->{
            var stored=invocation.callRealMethod();
            String key=invocation.getArgument(0);
            if(key.startsWith("exports/"+id+"/") && once.compareAndSet(false,true)) {
                uploaded.countDown();assertThat(resume.await(10,TimeUnit.SECONDS)).isTrue();
            }
            return stored;
        }).when(objects).put(anyString(),any(byte[].class),anyString());
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var task=pool.submit(()->{
                try {exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());return 200;}
                catch(ApiException e) {return e.status();}
            });
            assertThat(uploaded.await(10,TimeUnit.SECONDS)).isTrue();
            answers.save(id,"taller",new Save("lectura-escritura",true,5L),UUID.randomUUID().toString());
            resume.countDown();
            assertThat(task.get(10,TimeUnit.SECONDS)).isEqualTo(409);
            var state=repository.active(id);
            assertThat(state.export()).isNull();
            assertThat(state.revision()).isEqualTo(6);
            assertThat(state.usage().exportGenerations()).isEqualTo(1);
            assertThat(state.answers().get("turno").value()).isEqualTo("manana");
        } finally {resume.countDown();}
    }
    @Test void legacyInterruptedIntentRegeneratesWithoutSecondQuotaAndCurrentPdfIsReused() throws Exception {
        UUID id=filled(),key=UUID.randomUUID();
        var request=new ExportRequest(5L,true);
        String hash=intents.hash("POST","/sessions/"+id+"/export",request);
        var before=repository.active(id);
        UUID exportId=UUID.nameUUIDFromBytes((id+":"+key).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        // The previous application uploaded a PDF but stopped before committing its export.
        var legacyObject=objects.put("exports/"+id+"/"+exportId+".pdf",new byte[]{1,2,3},"application/pdf");
        var reserved=before.toBuilder().usage(new Session.Usage(5,1))
                .exportLease(new Session.ExportLease("interrupted",Instant.now().minusSeconds(1).getEpochSecond(),5,exportId,
                        "exports/"+id+"/"+exportId+".pdf")).build();
        var pending=new IdempotentIntent(key,hash,"PENDING","interrupted",Instant.now().minusSeconds(1).getEpochSecond(),
                0,null,true,before.expiresAt());
        repository.transact(List.of(repository.compareAndSet(before,repository.advance(before,reserved)),
                repository.putIntent(id,pending,"attribute_not_exists(PK)",Map.of(),Map.of())));
        assertThat(exports.export(id,request,key.toString()).status()).isEqualTo(200);
        assertThat(repository.active(id).usage().exportGenerations()).isEqualTo(1);
        var current=repository.active(id).export();
        assertThat(current.exportId()).isNotEqualTo(exportId);
        try(var document=org.apache.pdfbox.Loader.loadPDF(exports.content(id,current.exportId()))) {
            assertThat(document.getDocumentInformation().getCustomMetadataValue("PasoClaroTemplateId")).isEqualTo("taller-demo");
            assertThat(document.getDocumentInformation().getCustomMetadataValue("PasoClaroTemplateVersion")).isEqualTo("v1");
        }
        assertThat(objects.latest(legacyObject.key()).orElseThrow()).isEqualTo(legacyObject);
        exports.export(id,request,UUID.randomUUID().toString());
        assertThat(repository.active(id).export().exportId()).isEqualTo(current.exportId());
        assertThat(repository.active(id).usage().exportGenerations()).isEqualTo(1);
    }
    @Test void legacyPdfIsOutdatedAndRegeneratedWithoutLosingConfirmedAnswers() {
        UUID id=filled();
        exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());
        var before=repository.active(id);
        var raw=new LinkedHashMap<>(repository.raw(id));
        var oldExport=new LinkedHashMap<>(raw.get("export").m());
        oldExport.remove("templateAssetHash");
        raw.put("export",software.amazon.awssdk.services.dynamodb.model.AttributeValue.fromM(oldExport));
        rawClient.putItem(b->b.tableName(repository.tableName()).item(raw));
        assertThat(sessions.get(id).export().status()).isEqualTo("OUTDATED");
        assertThat(sessions.get(id).progress().currentStep()).isEqualTo("REVIEW");
        assertThatThrownBy(()->exports.content(id,before.export().exportId()))
                .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo("EXPORT_OUTDATED"));
        exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());
        var after=repository.active(id);
        assertThat(after.answers()).isEqualTo(before.answers());
        assertThat(after.revision()).isEqualTo(5);
        assertThat(after.export().exportId()).isNotEqualTo(before.export().exportId());
        assertThat(after.usage().exportGenerations()).isEqualTo(2);
        assertThat(sessions.get(id).export().status()).isEqualTo("READY");
    }
}
