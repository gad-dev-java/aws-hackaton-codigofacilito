package com.pasoclaro.api.application;

import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.PrivateObjectStore;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.SessionRequests.*;
import com.pasoclaro.common.session.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@org.springframework.test.context.ContextConfiguration(initializers=LocalTestDatabase.class)
class ExportValidationIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired ExportService exports;
    @Autowired DynamoSessionRepository repository;
    @MockitoSpyBean PrivateObjectStore objects;

    private UUID filled() {
        UUID id=sessions.create().session().sessionId();
        String[][] fields={{"nombreCompleto","Ana Demo"},{"domicilio","Calle Demo 123"},{"distrito","norte"},
                {"taller","manualidades"},{"turno","manana"}};
        long revision=0;
        for(var field:fields) answers.save(id,field[0],new Save(field[1],true,revision++),UUID.randomUUID().toString());
        return id;
    }
    private void replace(UUID id,String field,String value,String display) {
        var before=repository.active(id);
        var changed=new LinkedHashMap<>(before.answers());
        var answer=changed.get(field);
        changed.put(field,new Answer(field,value,display,true,answer.revision(),answer.updatedAt()));
        repository.transact(List.of(repository.compareAndSet(before,repository.advance(before,before.toBuilder().answers(changed).build()))));
    }
    private void rejected(UUID id,String field,int generations) {
        assertThatThrownBy(()->exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString()))
                .isInstanceOfSatisfying(ApiException.class,error->{
                    assertThat(error.status()).isEqualTo(422);
                    assertThat(error.code()).isEqualTo("VALIDATION_ERROR");
                    assertThat(error.errors()).anySatisfy(item->assertThat(item.fieldId()).isEqualTo(field));
                });
        var after=repository.active(id);
        assertThat(after.usage().exportGenerations()).isEqualTo(generations);
        assertThat(after.exportLease()).isNull();
        verify(objects,never()).put(startsWith("exports/"+id+"/"),any(byte[].class),anyString());
    }
    @Test void rejectsInvalidPersistedValuesBeforeReservingOrWritingPdf() {
        for(var invalid:new String[][]{{"nombreCompleto","Nombre 123","Nombre 123"},
                {"distrito","desconocido","Norte"},{"nombreCompleto","Ana Demo","Otra Demo"}}) {
            UUID id=filled();replace(id,invalid[0],invalid[1],invalid[2]);
            rejected(id,invalid[0],0);
            assertThat(repository.active(id).export()).isNull();
        }
    }
    @Test void revalidatesBeforeReusingAnExistingPdf() {
        UUID id=filled();
        exports.export(id,new ExportRequest(5L,true),UUID.randomUUID().toString());
        replace(id,"distrito","desconocido","Norte");clearInvocations(objects);
        rejected(id,"distrito",1);
    }
}
