package com.pasoclaro.api.application;
import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.persistence.DocumentRepository;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.session.Session;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;
/** Time-derived view only. GET never writes META, DOC, counters or cleanup rows. */
@Component
public class DocumentStatusProjector {
    private final DocumentRepository documents;private final Clock clock;private final DemoProperties config;
    public DocumentStatusProjector(DocumentRepository documents,Clock clock,DemoProperties config){this.documents=documents;this.clock=clock;this.config=config;}
    public InputDocument effective(InputDocument document){
        if(document.status().terminal() || document.deadlineAt().isAfter(clock.instant()))return document;
        boolean retained=document.original()!=null || document.retainedSource()!=null;
        var problem=problem(retained);
        return document.toBuilder().status(DocumentStatus.FAILED).problem(problem).build();
    }
    private DocumentProblem problem(boolean retained){
        return new DocumentProblem("ANALYSIS_FAILED",retained?
            "No pudimos terminar la preparación a tiempo. Tu avance confirmado se conserva.":
            "No hemos confirmado el archivo a tiempo. Elige otra captura o usa el ejemplo.",
            retained,retained?List.of("RETRY_ANALYSIS","CHOOSE_FILE","USE_EXAMPLE"):List.of("CHOOSE_FILE","USE_EXAMPLE"));
    }
    public Session project(Session session){
        if(session.activeDocument()==null || session.guideReady() || session.activeDocument().status().terminal())return session;
        var row=documents.get(session.sessionId(),session.activeDocument().documentId());
        DocumentSummary summary;
        if(row.isPresent()){
            var original=row.get();
            // A newer terminal DOC does not authorize inventing a guide for an older META read.
            if(original.status().terminal())return session;
            var visible=effective(original);
            if(visible.status()!=DocumentStatus.FAILED)return session;
            summary=visible.summary();
        }else{
            var doc=session.activeDocument();
            if(doc.createdAt().plusSeconds(config.compute().documentProcessor().jobDeadlineSeconds()).isAfter(clock.instant()))return session;
            summary=new DocumentSummary(doc.documentId(),DocumentStatus.FAILED,doc.fileName(),doc.contentType(),doc.fileSizeBytes(),doc.pageCount(),
                doc.createdAt(),doc.updatedAt(),problem(false));
        }
        return session.toBuilder().activeDocument(summary).guide(new PreparedGuide.Reference("FAILED",null,null,null,null,summary.documentId()))
            .currentStep("PREPARATION").currentFieldId(null).build();
    }
}
