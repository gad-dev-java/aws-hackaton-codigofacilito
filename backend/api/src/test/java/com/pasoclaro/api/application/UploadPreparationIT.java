package com.pasoclaro.api.application;
import com.pasoclaro.api.persistence.LocalTestDatabase;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.DocumentRequests;
import com.pasoclaro.api.web.dto.SessionRequests.*;
import jakarta.validation.Validator;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@ContextConfiguration(initializers=LocalTestDatabase.class)
class UploadPreparationIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired ExportService exports;
    @Autowired Validator validator;
    @Autowired JsonMapper json;
    @Test void initialUploadIsWaitingWithoutImportedAnswersOrExport(){
        var created=sessions.create("UPLOAD");var snapshot=created.session();
        assertThat(snapshot.status()).isEqualTo("PREPARING");
        assertThat(snapshot.source().mode()).isEqualTo("UPLOAD");
        assertThat(snapshot.source().document()).isNull();
        assertThat(snapshot.guide().status()).isEqualTo("WAITING");
        assertThat(snapshot.guide().origin()).isNull();
        assertThat(snapshot.guide().items()).isEmpty();
        assertThat(snapshot.progress().currentStep()).isEqualTo("PREPARATION");
        assertThat(snapshot.progress().canExport()).isFalse();
        assertThat(snapshot.answers().values()).allMatch(v->v==null);
        assertThat(snapshot.pollAfterSeconds()).isEqualTo(2);
        assertThatThrownBy(()->answers.save(snapshot.sessionId(),"nombreCompleto",new Save("Ana Demo",true,0L),UUID.randomUUID().toString()))
            .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo("GUIDE_NOT_READY"));
        assertThatThrownBy(()->exports.export(snapshot.sessionId(),new ExportRequest(0L,true),UUID.randomUUID().toString()))
            .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.code()).isEqualTo("GUIDE_NOT_READY"));
    }
    @Test void uploadRequestEnforcesTypeBasenameAndExplicitNullableDocument(){
        var valid=new DocumentRequests.Upload("😀".repeat(116)+".pdf","application/pdf",100L,null);
        assertThat(validator.validate(valid)).isEmpty();
        assertThat(validator.validate(new DocumentRequests.Upload("../demo.pdf","application/pdf",100L,null))).isNotEmpty();
        assertThat(validator.validate(new DocumentRequests.Upload("demo.png","application/pdf",100L,null))).isNotEmpty();
        assertThat(validator.validate(new DocumentRequests.Upload("demo.pdf","application/pdf",5242881L,null))).isNotEmpty();
        String body="{\"fileName\":\"demo.pdf\",\"contentType\":\"application/pdf\",\"fileSizeBytes\":100";
        assertThatThrownBy(()->json.readValue(body+"}",DocumentRequests.Upload.class)).isInstanceOf(RuntimeException.class);
        assertThat(json.readValue(body+",\"expectedDocumentId\":null}",DocumentRequests.Upload.class).expectedDocumentId()).isNull();
        assertThatThrownBy(()->json.readValue(body+",\"expectedDocumentId\":null,\"declaredFormatValid\":true}",DocumentRequests.Upload.class)).isInstanceOf(RuntimeException.class);
    }
}
