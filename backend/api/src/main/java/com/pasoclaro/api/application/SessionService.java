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
    private final GuideResolver guides;
    private final DocumentStatusProjector documentStatus;
    public SessionService(DynamoSessionRepository repository,DemoControlRepository control,SessionTokenService tokens,
            TemplateRepository templates,SessionResponseMapper mapper,ProgressCalculator progress,
            DemoProperties config,RuntimeSettings settings,PrivateObjectStore objects,Clock clock,ServiceIds ids,GuideResolver guides,DocumentStatusProjector documentStatus) {
        this.repository=repository;this.control=control;this.tokens=tokens;this.templates=templates;
        this.mapper=mapper;this.progress=progress;this.config=config;this.settings=settings;this.objects=objects;this.clock=clock;this.ids=ids;this.guides=guides;this.documentStatus=documentStatus;
    }
    public void requireMutations() {
        if(!control.current().enabled()) throw ApiException.unavailable("DEMO_UNAVAILABLE");
    }
    public SessionSnapshotResponse.Created create(){return create("EXAMPLE");}
    public SessionSnapshotResponse.Created create(String mode) {
        if(!Set.of("EXAMPLE","UPLOAD").contains(mode))throw ApiException.of(422,"VALIDATION_ERROR","Elige el ejemplo o la captura.");

        requireMutations();
        var issued=tokens.issue();
        var now=clock.instant();
        var answers=new LinkedHashMap<String,Answer>();
        FormField.IDS.forEach(id -> answers.put(id,null));
        var session=Session.builder().sessionId(ids.next()).tokenHash(issued.hash())
                .createdAt(now).updatedAt(now).expiresAt(now.plusSeconds(config.storage().sessionLifetimeSeconds()).getEpochSecond())
                .accessState("ACTIVE").templateId("taller-demo").templateVersion("v1").inputMode(mode)
                .guide("EXAMPLE".equals(mode)?guideReference():new PreparedGuide.Reference("WAITING",null,null,null,null,null)).revision(0).stateVersion(0L).answers(answers).currentStep("FORM").currentFieldId("nombreCompleto")
                .usage(new Session.Usage(0,0,0)).build();
        session=withProgress(session);
        try { repository.transact(List.of(control.reserveSession(),repository.create(session))); }
        catch(TransactionCanceledException e) {
            requireMutations();throw ApiException.quota("DEMO");
        }
        return new SessionSnapshotResponse.Created(snapshot(session),issued.token(),"Bearer");
    }
    PreparedGuide.Reference guideReference() {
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
        session=documentStatus.project(session);
        var guide=guides.resolve(session);
        return mapper.snapshot(session,templates.template(),guide,progress.calculate(session,templates.template()));
    }
    public void requireReady(Session session){
        if(!session.guideReady())throw ApiException.of(409,"GUIDE_NOT_READY","Espera a que preparemos la guía o usa el ejemplo.");
        guides.resolve(session);
    }
    public Session withProgress(Session session) {
        var p=progress.calculate(session,templates.template());
        return session.toBuilder().currentStep(p.currentStep()).currentFieldId(p.currentFieldId()).build();
    }
}
