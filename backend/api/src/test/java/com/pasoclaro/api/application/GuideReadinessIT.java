package com.pasoclaro.api.application;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.*;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.DocumentRequests;
import com.pasoclaro.api.web.dto.SessionRequests.*;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.session.Session;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.api.persistence.DynamoValues.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class GuideReadinessIT {
    @Autowired SessionService sessions;@Autowired AnswerService answers;@Autowired ExportService exports;@Autowired DocumentService uploads;
    @Autowired DynamoSessionRepository repo;@Autowired DocumentRepository docs;@Autowired DynamoDbClient db;@Autowired JsonMapper json;
    @Autowired TemplateRepository templates;@Autowired GuideResolver resolver;
    @MockitoSpyBean PrivateObjectStore objects;
    UUID filled(){
        UUID id=sessions.create().session().sessionId();long revision=0;
        for(var field:new String[][]{{"nombreCompleto","Ana Demo"},{"domicilio","Calle Demo 123"},{"distrito","norte"},{"taller","manualidades"},{"turno","manana"}})
            answers.save(id,field[0],new Save(field[1],true,revision++),UUID.randomUUID().toString());
        return id;
    }
    void pending(UUID id){
        uploads.authorize(id,new DocumentRequests.Upload("demo.pdf","application/pdf",100L,null),UUID.randomUUID().toString());
    }
    void ready(UUID id) throws Exception{
        var before=repo.active(id);var doc=docs.get(id,before.activeDocument().documentId()).orElseThrow();
        var sources=templates.template().fields().stream().map(f->new RecognizedSource(f.id(),f.instruction().id(),f.instruction().text(),1,
            List.of(new RecognizedSource.Point(.1,.1),new RecognizedSource.Point(.8,.1),new RecognizedSource.Point(.8,.2),new RecognizedSource.Point(.1,.2)),99)).toList();
        doc=doc.toBuilder().status(DocumentStatus.READY).recognizedSources(sources).guideContextHash(resolver.contextHash())
            .original(new ObjectReference(doc.uploadKey(),"source-version","a".repeat(64),100)).build();
        byte[] bytes=Files.readAllBytes(Path.of("../../contracts/bedrock-guide.example.json"));
        var object=objects.put("guides/"+resolver.contextHash()+"/"+ObjectHashes.sha256(bytes)+".json",bytes,"application/json");
        var row=new LinkedHashMap<>(attributeMap(json.convertValue(doc,new TypeReference<Map<String,Object>>(){})));
        row.putAll(DynamoSessionRepository.key(id,"DOC#"+doc.documentId()));db.putItem(b->b.tableName(repo.tableName()).item(row));
        var ref=new PreparedGuide.Reference("READY","GENERATED",object.key(),object.versionId(),object.sha256(),doc.documentId(),resolver.contextHash());
        var after=sessions.withProgress(before.toBuilder().activeDocument(doc.summary()).guide(ref).build());
        repo.transact(List.of(repo.compareAndSet(before,repo.advance(before,after))));
    }
    void code(Runnable action,String code){assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo(code));}
    @Test void pendingCaptureBlocksWriteExportAndDownloadThenReusesUnchangedPdf() throws Exception{
        UUID id=filled();exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());
        var original=repo.active(id);byte[] pdf=exports.content(id,original.export().exportId());
        pending(id);var waiting=repo.active(id);
        code(()->answers.save(id,"nombreCompleto",new Save("Otra Demo",true,5L),UUID.randomUUID().toString()),"GUIDE_NOT_READY");
        code(()->exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString()),"GUIDE_NOT_READY");
        code(()->exports.content(id,original.export().exportId()),"GUIDE_NOT_READY");
        assertThat(waiting.answers()).isEqualTo(original.answers());assertThat(waiting.revision()).isEqualTo(5);
        assertThat(waiting.export()).isEqualTo(original.export());
        assertThat(sessions.get(id).status()).isEqualTo("PREPARING");
        ready(id);var restored=sessions.get(id);
        assertThat(restored.status()).isEqualTo("COMPLETED");assertThat(restored.guide().origin()).isEqualTo("GENERATED");
        assertThat(restored.guide().items().stream().map(i->i.source().documentId())).containsOnly(restored.source().document().documentId());
        exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());
        assertThat(repo.active(id).usage().exportGenerations()).isEqualTo(original.usage().exportGenerations());
        assertThat(exports.content(id,original.export().exportId())).isEqualTo(pdf);
        assertThat(repo.active(id).export()).isEqualTo(original.export());
    }
    @Test void missingGeneratedObjectCannotEnableWriteOrConsumeAnotherPdf() throws Exception{
        UUID id=filled();pending(id);ready(id);var before=repo.active(id);
        var ref=before.guide();var changed=before.toBuilder().guide(new PreparedGuide.Reference("READY","GENERATED",ref.objectKey(),"nonexistent-version",
            ref.sha256(),ref.documentId(),ref.contextHash())).build();
        repo.transact(List.of(repo.compareAndSet(before,repo.advance(before,changed))));
        code(()->answers.save(id,"nombreCompleto",new Save("Otra Demo",true,5L),UUID.randomUUID().toString()),"DEPENDENCY_UNAVAILABLE");
        code(()->exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString()),"DEPENDENCY_UNAVAILABLE");
        assertThat(repo.active(id).revision()).isEqualTo(5);assertThat(repo.active(id).usage().exportGenerations()).isZero();
    }
    @Test void guideChangeDuringPdfReadIsDetectedBeforeServing() throws Exception{
        UUID id=filled();exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());var exported=repo.active(id).export();
        doAnswer(call->{
            byte[] data=(byte[])call.callRealMethod();pending(id);return data;
        }).when(objects).readBounded(eq(exported.objectKey()),eq(exported.versionId()),anyInt());
        code(()->exports.content(id,exported.exportId()),"GUIDE_NOT_READY");
        assertThat(repo.active(id).revision()).isEqualTo(5);assertThat(repo.active(id).export()).isEqualTo(exported);
    }
}
