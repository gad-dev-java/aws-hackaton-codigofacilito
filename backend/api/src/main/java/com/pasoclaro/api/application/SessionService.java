package com.pasoclaro.api.application;

import com.pasoclaro.api.config.*;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.security.SessionTokenService;
import com.pasoclaro.api.storage.PrivateObjectStore;
import com.pasoclaro.api.web.*;
import com.pasoclaro.api.web.dto.SessionSnapshotResponse;
import com.pasoclaro.common.form.*;
import com.pasoclaro.common.session.*;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

@Service
public class SessionService {
    private final DynamoSessionRepository repository;
    private final DemoControlRepository control;
    private final SessionTokenService tokens;
    private final TemplateRepository templates;
    private final SessionResponseMapper mapper;
    private final ProgressCalculator progress;
    private final DemoProperties config;
    private final RuntimeSettings settings;
    private final PrivateObjectStore objects;
    private final Clock clock;
    private final ServiceIds ids;
    public SessionService(DynamoSessionRepository repository,DemoControlRepository control,SessionTokenService tokens,
            TemplateRepository templates,SessionResponseMapper mapper,ProgressCalculator progress,
            DemoProperties config,RuntimeSettings settings,PrivateObjectStore objects,Clock clock,ServiceIds ids) {
        this.repository=repository;this.control=control;this.tokens=tokens;this.templates=templates;
        this.mapper=mapper;this.progress=progress;this.config=config;this.settings=settings;this.objects=objects;this.clock=clock;this.ids=ids;
    }
    public void requireMutations() {
        if(!control.current().enabled()) throw ApiException.unavailable("DEMO_UNAVAILABLE");
    }
    public SessionSnapshotResponse.Created create() {
        requireMutations();
        var issued=tokens.issue();
        var now=clock.instant();
        var answers=new LinkedHashMap<String,Answer>();
        FormField.IDS.forEach(id -> answers.put(id,null));
        var session=Session.builder().sessionId(ids.next()).tokenHash(issued.hash())
                .createdAt(now).updatedAt(now).expiresAt(now.plusSeconds(config.storage().sessionLifetimeSeconds()).getEpochSecond())
                .accessState("ACTIVE").templateId("taller-demo").templateVersion("v1").inputMode("EXAMPLE")
                .guide(guideReference()).revision(0).answers(answers).currentStep("FORM").currentFieldId("nombreCompleto")
                .usage(new Session.Usage(0,0)).build();
        try { repository.transact(List.of(control.reserveSession(),repository.create(session))); }
        catch(TransactionCanceledException e) {
            requireMutations();throw ApiException.quota("DEMO");
        }
        return new SessionSnapshotResponse.Created(snapshot(session),issued.token(),"Bearer");
    }
    private PreparedGuide.Reference guideReference() {
        String key=templates.assetPrefix()+"guide.json";
        var object=objects.latest(key).orElseGet(() -> {
            if(settings.dynamodbEndpoint()==null || settings.dynamodbEndpoint().isBlank())
                throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
            return objects.put(key,templates.bytes("guide.json"),"application/json");
        });
        if(!templates.template().assetHashes().get("guide.json").equals(object.sha256()))
            throw ApiException.unavailable("DEPENDENCY_UNAVAILABLE");
        return new PreparedGuide.Reference("READY","PREPARED",key,object.versionId(),object.sha256(),null);
    }
    public SessionSnapshotResponse get(UUID id) { return snapshot(repository.active(id)); }
    public SessionSnapshotResponse snapshot(Session session) {
        return mapper.snapshot(session,templates.template(),templates.guide(),progress.calculate(session,templates.template()));
    }
    public Session withProgress(Session session) {
        var p=progress.calculate(session,templates.template());
        return session.toBuilder().currentStep(p.currentStep()).currentFieldId(p.currentFieldId()).build();
    }
}
