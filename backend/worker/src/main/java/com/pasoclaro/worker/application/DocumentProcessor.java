package com.pasoclaro.worker.application;

import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.*;
import com.pasoclaro.worker.storage.WorkerObjectStore;
import java.time.*;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.*;
@Service @Profile("lambda")
public class DocumentProcessor implements DocumentJobHandler {
    private static final Logger log=LoggerFactory.getLogger(DocumentProcessor.class);
    private static final class Superseded extends RuntimeException{}
    private final DocumentJobRepository jobs;private final WorkerObjectStore objects;private final TextractTextExtractor extractor;
    private final GuideGenerationService generation;private final GuideResources resources;private final WorkerProperties config;
    private final Clock clock;private final DocumentEventParser parser;
    public DocumentProcessor(DocumentJobRepository jobs,WorkerObjectStore objects,TextractTextExtractor extractor,
            GuideGenerationService generation,GuideResources resources,WorkerProperties config,Clock clock,@Value("${pasoclaro.bucket-name}") String bucket){
        this.jobs=jobs;this.objects=objects;this.extractor=extractor;this.generation=generation;this.resources=resources;
        this.config=config;this.clock=clock;this.parser=new DocumentEventParser(bucket,config.aws().region());
    }
    @Override public void process(S3Event notification){
        if(notification==null || notification.getRecords()==null)return;
        long end=System.nanoTime()+Duration.ofSeconds(Math.max(1,config.compute().documentProcessor().timeoutSeconds()-5)).toNanos();
        for(var record:notification.getRecords()){
            if(System.nanoTime()>=end)return;
            var event=parser.parse(record);if(event.isEmpty())continue;
            var claim=jobs.claim(event.get(),resources.assetHash(),resources.profileHash());
            if(claim.isPresent())process(claim.get(),end);
            else try{
                if(jobs.discardLate(event.get()))objects.deleteInputVersion(event.get().key(),event.get().versionId());
            }catch(RuntimeException cleanup){log.warn("document_input_cleanup_pending documentId={}",event.get().documentId());}
        }
    }
    private void process(DocumentJobRepository.Claim initial,long invocationEnd){
        var claim=initial;ObjectReference analysis=null;boolean attached=false,superseded=false;
        Runnable guard=()->{
            if(System.nanoTime()>=invocationEnd)throw new GuideGenerationService.Failed(true);
            if(!jobs.current(initial.document(),initial.owner()))throw new Superseded();
        };
        try{
            guard.run();
            var verified=new DocumentPreflight(objects).verify(claim.document());
            var next=jobs.transition(claim,d->d.toBuilder().original(verified.original()).build(),null,resources.template());
            if(next.isEmpty())throw new Superseded();claim=next.get();
            Duration remaining=Duration.ofNanos(Math.max(1,invocationEnd-System.nanoTime()));
            Instant deadline=clock.instant().plus(remaining);
            if(claim.document().deadlineAt().isBefore(deadline))deadline=claim.document().deadlineAt();
            var input=claim.document().toBuilder().deadlineAt(deadline).build();
            var extracted=claim.document().analysis()==null?extractor.extract(input,guard):resumeAnalysis(claim.document(),guard);
            analysis=extracted.analysis();
            guard.run();
            var sources=new KnownFormRecognizer().recognize(extracted.document(),resources.profile());
            ObjectReference analysisRef=analysis;
            next=jobs.transition(claim,d->d.toBuilder().status(DocumentStatus.PREPARING_GUIDE).analysis(analysisRef)
                .recognizedSources(sources).guideContextHash(resources.contextHash()).build(),null,resources.template());
            if(next.isEmpty())throw new Superseded();claim=next.get();attached=true;
            var guide=generation.generate(sources,deadline,guard);
            guard.run();
            var reference=new PreparedGuide.Reference("READY","GENERATED",guide.object().key(),guide.object().versionId(),
                guide.object().sha256(),claim.document().documentId(),guide.contextHash());
            next=jobs.transition(claim,d->d.toBuilder().status(DocumentStatus.READY).problem(null).build(),reference,resources.template());
            if(next.isEmpty())throw new Superseded();
            log.info("document_job_finished documentId={} status=READY cacheHit={}",claim.document().documentId(),guide.cacheHit());
        }catch(Superseded discarded){
            superseded=true;
        }catch(RuntimeException failed){
            var classified=new DocumentProblemClassifier().classify(failed,jobs.document(claim.document().sessionId(),claim.document().documentId()));
            fail(claim,classified);
        }finally{
            if(analysis!=null && (!attached || superseded)){
                try{objects.deleteAnalysis(analysis);}catch(RuntimeException cleanup){log.warn("document_analysis_cleanup_pending documentId={}",initial.document().documentId());}
            }
            jobs.release(initial);
        }
    }
    private TextractTextExtractor.Extracted resumeAnalysis(InputDocument document,Runnable guard){
        guard.run();var ref=document.analysis();
        if(ref.sha256()==null || !ref.key().equals("analyses/"+document.sessionId()+"/"+document.documentId()+"/"+ref.sha256()+".json")
                || ref.sizeBytes()>2097152)throw new GuideGenerationService.Failed(false);
        byte[] bytes=objects.readBounded(ref,2097152);
        if(bytes.length!=ref.sizeBytes() || !com.pasoclaro.worker.storage.S3WorkerObjectStore.hash(bytes).equals(ref.sha256()))
            throw new GuideGenerationService.Failed(false);
        var mapper=tools.jackson.databind.json.JsonMapper.builder().enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
        var ocr=mapper.readValue(bytes,OcrDocument.class);guard.run();
        return new TextractTextExtractor.Extracted(ocr,ref);
    }
    private void fail(DocumentJobRepository.Claim claim,DocumentProblemClassifier.Failure failure){
        jobs.transition(claim,d->d.toBuilder().status(failure.status()).problem(failure.problem()).build(),null,resources.template());
        log.warn("document_job_failed documentId={} status={} code={}",claim.document().documentId(),failure.status(),failure.problem().code());
    }
}
