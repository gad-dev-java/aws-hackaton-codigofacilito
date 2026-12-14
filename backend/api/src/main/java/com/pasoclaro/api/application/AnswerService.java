package com.pasoclaro.api.application;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.web.*;
import com.pasoclaro.api.web.dto.SessionRequests.Save;
import com.pasoclaro.common.session.*;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;

@Service
public class AnswerService {
    private final DynamoSessionRepository repository;
    private final SessionService sessions;
    private final TemplateRepository templates;
    private final IntentSupport intents;
    private final DemoProperties config;
    private final Clock clock;
    public AnswerService(DynamoSessionRepository repository,SessionService sessions,TemplateRepository templates,
            IntentSupport intents,DemoProperties config,Clock clock) {
        this.repository=repository;this.sessions=sessions;this.templates=templates;this.intents=intents;this.config=config;this.clock=clock;
    }
    public IntentSupport.Reply save(UUID id,String field,Save request,String rawKey) {
        UUID key=intents.key(rawKey);
        String hash=intents.hash("PATCH","/sessions/"+id+"/answers/"+field,request);
        for(int attempt=0;attempt<2;attempt++) {
            var before=repository.active(id);
            var existing=intents.existing(before,key,hash);
            if(existing.isPresent()) return intents.completed(existing.get());
            sessions.requireMutations();
            sessions.requireReady(before);
            if(before.revision()!=request.expectedRevision()) throw ApiException.conflict(before.revision());
            var result=templates.validator().validate(templates.template(),field,request.value());
            if(!result.valid()) throw new ApiException(422,"VALIDATION_ERROR","Revisa la respuesta indicada.",false,null,null,
                    List.of(new ApiProblem.FieldError(com.pasoclaro.common.form.FormField.IDS.contains(field)?field:null,
                            "/value",result.code(),result.message())));
            if(before.usage().confirmedWrites()>=config.limits().maxConfirmedWritesPerSession()) throw ApiException.quota("SESSION");
            var answers=new LinkedHashMap<>(before.answers());
            var now=clock.instant();
            answers.put(field,new Answer(field,result.value(),result.displayValue(),true,before.revision()+1,now));
            var after=sessions.withProgress(before.toBuilder().answers(answers).revision(before.revision()+1).updatedAt(now)
                    .export(before.export()==null?null:before.export().outdated()).exportLease(null)
                    .usage(before.usage().withConfirmedWrite()).build());
            after=repository.advance(before,after);
            var completed=intents.success(key,hash,200,sessions.snapshot(after),after.expiresAt(),false);
            try {
                repository.transact(List.of(repository.compareAndSet(before,after),
                        repository.putIntent(id,completed,"attribute_not_exists(PK)",Map.of(),Map.of())));
                return intents.reply(completed);
            } catch(TransactionCanceledException e) {
                var fresh=repository.active(id);
                var replay=intents.existing(fresh,key,hash);
                if(replay.isPresent()) return intents.completed(replay.get());
                if(fresh.revision()!=request.expectedRevision()) throw ApiException.conflict(fresh.revision());
                if(attempt==1) throw intents.pending();
            }
        }
        throw intents.pending();
    }
}
