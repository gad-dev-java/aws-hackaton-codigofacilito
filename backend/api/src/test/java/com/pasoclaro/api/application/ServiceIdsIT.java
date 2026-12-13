package com.pasoclaro.api.application;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.persistence.DynamoSessionRepository;
import com.pasoclaro.api.persistence.LocalTestDatabase;
import com.pasoclaro.api.security.SessionTokenService;
import com.pasoclaro.api.storage.PrivateObjectStore;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.api.web.dto.SessionRequests.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false")
@org.springframework.test.context.ContextConfiguration(initializers=LocalTestDatabase.class)
class ServiceIdsIT {
    @Autowired SessionService sessions;
    @Autowired AnswerService answers;
    @Autowired ExportService exports;
    @Autowired DynamoSessionRepository repository;
    @Autowired SessionTokenService tokens;
    @Autowired DemoProperties config;
    @MockitoBean ServiceIds ids;
    @MockitoBean Clock clock;
    @MockitoSpyBean PrivateObjectStore objects;

    @Test void controlledSessionAndLeaseIdsPreserveAccessAndInterruptedGenerationSemantics() {
        UUID id=UUID.fromString("11111111-2222-4333-8444-555555555555");
        UUID firstOwner=UUID.fromString("22222222-2222-4333-8444-555555555555");
        UUID secondOwner=UUID.fromString("33333333-2222-4333-8444-555555555555");
        Instant start=Instant.parse("2026-12-13T16:00:00Z");
        when(clock.instant()).thenReturn(start);when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(ids.next()).thenReturn(id,firstOwner,secondOwner);
        var created=sessions.create();
        assertThat(created.session().sessionId()).isEqualTo(id);
        assertThat(tokens.matches(created.accessToken(),repository.active(id).tokenHash())).isTrue();
        String[][] fields={{"nombreCompleto","Ana Demo"},{"domicilio","Calle Demo 123"},{"distrito","centro"},
                {"taller","manualidades"},{"turno","manana"}};
        long revision=0;
        for(var field:fields)answers.save(id,field[0],new Save(field[1],true,revision++),UUID.randomUUID().toString());
        var before=repository.active(id);
        var owners=new ArrayList<String>();
        doAnswer(invocation->{
            owners.add(repository.active(id).exportLease().owner());
            if(owners.size()==1)throw new IllegalStateException("Simulated interruption before upload");
            return invocation.callRealMethod();
        }).when(objects).put(startsWith("exports/"+id+"/"),any(byte[].class),eq("application/pdf"));
        UUID key=UUID.randomUUID();var request=new ExportRequest(5L,true);
        assertThatThrownBy(()->exports.export(id,request,key.toString()))
                .isInstanceOfSatisfying(ApiException.class,error->assertThat(error.code()).isEqualTo("EXPORT_UNAVAILABLE"));
        var reserved=repository.active(id);
        assertThat(reserved.exportLease().owner()).isEqualTo(firstOwner.toString());
        UUID reservedExport=reserved.exportLease().exportId();
        assertThat(reserved.usage().exportGenerations()).isEqualTo(1);
        when(clock.instant()).thenReturn(start.plusSeconds(config.http().idempotencyLeaseSeconds()+1));
        assertThat(exports.export(id,request,key.toString()).status()).isEqualTo(200);
        var after=repository.active(id);
        assertThat(owners).containsExactly(firstOwner.toString(),secondOwner.toString());
        assertThat(after.exportLease()).isNull();
        assertThat(after.export().exportId()).isEqualTo(reservedExport);
        assertThat(after.revision()).isEqualTo(5);
        assertThat(after.answers()).isEqualTo(before.answers());
        assertThat(after.usage().exportGenerations()).isEqualTo(1);
        assertThat(exports.export(id,request,key.toString()).replayed()).isTrue();
        assertThat(exports.export(id,request,UUID.randomUUID().toString()).status()).isEqualTo(200);
        assertThat(repository.active(id).export().exportId()).isEqualTo(reservedExport);
        assertThat(repository.active(id).usage().exportGenerations()).isEqualTo(1);
        verify(ids,times(3)).next();
    }
}
