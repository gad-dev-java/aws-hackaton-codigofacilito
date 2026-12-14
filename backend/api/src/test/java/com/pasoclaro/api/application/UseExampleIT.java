package com.pasoclaro.api.application;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.DocumentRequests;
import com.pasoclaro.api.web.dto.SessionRequests.*;
import com.pasoclaro.common.document.DocumentStatus;
import com.pasoclaro.worker.application.DocumentEventParser;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.DocumentJobRepository;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ContextConfiguration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class UseExampleIT {
    @Autowired SessionService sessions;@Autowired AnswerService answers;@Autowired ExportService exports;@Autowired DocumentService documents;
    @Autowired DynamoSessionRepository repo;@Autowired DemoControlRepository controls;@Autowired DocumentRepository rows;
    @Autowired DynamoDbClient db;@Autowired JsonMapper json;@Autowired Clock clock;@Autowired Environment environment;
    @Autowired TemplateRepository templates;@Autowired RecognitionProfileRepository profiles;
    UUID upload(UUID id){
        documents.authorize(id,new DocumentRequests.Upload("demo.pdf","application/pdf",100L,null),UUID.randomUUID().toString());
        return repo.active(id).activeDocument().documentId();
    }
    void code(Runnable call,String code){assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo(code));}
    @Test void usesPreparedGuideWithoutLosingAnswersExpiryRevisionOrPreviousPdf(){
        UUID id=sessions.create().session().sessionId();long revision=0;
        for(var field:new String[][]{{"nombreCompleto","Ana Demo"},{"domicilio","Calle Demo s/n"},{"distrito","centro"},{"taller","manualidades"},{"turno","manana"}})
            answers.save(id,field[0],new Save(field[1],true,revision++),UUID.randomUUID().toString());
        exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());var original=repo.active(id);byte[] pdf=exports.content(id,original.export().exportId());
        UUID doc=upload(id);long global=controls.current().analysisAttempts();String key=UUID.randomUUID().toString();
        var response=documents.example(id,new DocumentRequests.Example(doc),key);assertThat(response.status()).isEqualTo(200);
        var after=repo.active(id);assertThat(after.inputMode()).isEqualTo("EXAMPLE");assertThat(after.activeDocument()).isNull();
        assertThat(after.guide().origin()).isEqualTo("PREPARED");assertThat(after.guideReady()).isTrue();
        assertThat(after.answers()).isEqualTo(original.answers());assertThat(after.revision()).isEqualTo(original.revision());
        assertThat(after.expiresAt()).isEqualTo(original.expiresAt());assertThat(after.export()).isEqualTo(original.export());
        assertThat(after.usage().documentCount()).isEqualTo(1);assertThat(controls.current().analysisAttempts()).isEqualTo(global);
        assertThat(exports.content(id,after.export().exportId())).isEqualTo(pdf);
        var replay=documents.example(id,new DocumentRequests.Example(doc),key);assertThat(replay.replayed()).isTrue();assertThat(replay.body()).isEqualTo(response.body());
        code(()->documents.example(id,new DocumentRequests.Example(doc),UUID.randomUUID().toString()),"DOCUMENT_CONFLICT");
    }
    @Test void acceptsExplicitNullForUploadWithoutDocumentButDoesNotAcceptChangedReplayBody(){
        UUID id=sessions.create("UPLOAD").session().sessionId();String key=UUID.randomUUID().toString();
        assertThat(documents.example(id,new DocumentRequests.Example(null),key).status()).isEqualTo(200);
        assertThat(repo.active(id).guideReady()).isTrue();assertThat(repo.active(id).usage().documentCount()).isZero();
        code(()->documents.example(id,new DocumentRequests.Example(UUID.randomUUID()),key),"IDEMPOTENCY_KEY_REUSED");
    }
    @Test void priorWorkerLosesPublicationRightsAfterExampleSelection(){
        UUID id=sessions.create().session().sessionId();UUID document=upload(id);var row=rows.get(id,document).orElseThrow();
        var config=Binder.get(environment).bind("",Bindable.of(WorkerProperties.class)).get();
        var jobs=new DocumentJobRepository(db,repo.tableName(),json,clock,UUID::randomUUID,config);
        var claim=jobs.claim(new DocumentEventParser.Event(id,document,row.uploadKey(),"test-version",100),templates.pdfAssetHash(),profiles.hash()).orElseThrow();
        documents.example(id,new DocumentRequests.Example(document),UUID.randomUUID().toString());
        assertThat(jobs.current(claim.document(),claim.owner())).isFalse();
        assertThat(jobs.transition(claim,d->d.toBuilder().status(DocumentStatus.PREPARING_GUIDE).build(),null,templates.template())).isEmpty();
        assertThat(repo.active(id).guide().origin()).isEqualTo("PREPARED");jobs.release(claim);
    }
}
