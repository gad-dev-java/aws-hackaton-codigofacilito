package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.document.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.storage.WorkerObjectStore;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.*;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.textract.model.*;
import tools.jackson.databind.json.JsonMapper;
@Component @Profile("lambda")
public class TextractTextExtractor {
    private final TextractClient client;private final WorkerObjectStore objects;private final String bucket;
    private final WorkerProperties config;private final JsonMapper json;private final Clock clock;
    public TextractTextExtractor(TextractClient client,WorkerObjectStore objects,@Value("${pasoclaro.bucket-name}") String bucket,
            WorkerProperties config,JsonMapper json,Clock clock){
        this.client=client;this.objects=objects;this.bucket=bucket;this.config=config;this.json=json;this.clock=clock;
    }
    public record Extracted(OcrDocument document,ObjectReference analysis){
        @Override public String toString(){return "Extracted[pages="+document.pageCount()+"]";}
    }
    public Extracted extract(InputDocument document,Runnable revalidate){
        var response=invoke(document,revalidate);
        var mapped=new OcrResultMapper().map(response);
        byte[] bytes=json.writeValueAsBytes(mapped);
        if(bytes.length>2*1024*1024)throw new DocumentRejectedException("UNREADABLE_DOCUMENT");
        revalidate.run();
        return new Extracted(mapped,objects.writeAnalysis(document.sessionId(),document.documentId(),bytes));
    }
    private DetectDocumentTextResponse invoke(InputDocument document,Runnable revalidate){
        var limits=config.limits().outbound();
        long end=System.nanoTime()+Duration.ofSeconds(limits.workerTotalDeadlineSecondsPerService()).toNanos();
        for(int attempt=1;;attempt++){
            revalidate.run();
            Duration remaining=remainingDuration(end,document.deadlineAt());
            Duration configured=Duration.ofSeconds(limits.workerAttemptTimeoutSeconds());
            Duration timeout=remaining.compareTo(configured)<0?remaining:configured;
            var source=document.original();
            var request=DetectDocumentTextRequest.builder().document(Document.builder().s3Object(S3Object.builder()
                .bucket(bucket).name(source.key()).version(source.versionId()).build()).build())
                .overrideConfiguration(b->b.apiCallAttemptTimeout(timeout).apiCallTimeout(remaining)).build();
            try{
                return client.detectDocumentText(request);
            }catch(SdkServiceException error){
                if(attempt>=limits.maxApplicationAttempts() || !(error.isThrottlingException() || error.statusCode()>=500))throw error;
            }catch(SdkClientException error){
                if(attempt>=limits.maxApplicationAttempts())throw error;
            }
            if(Duration.ofNanos(Math.max(0,end-System.nanoTime())).toMillis()<=limits.backoffBaseMilliseconds())
                throw new IllegalStateException("Plazo OCR agotado");
            try{Thread.sleep(limits.backoffBaseMilliseconds());}
            catch(InterruptedException stopped){Thread.currentThread().interrupt();throw new IllegalStateException("OCR interrumpido");}
        }
    }
    private Duration remainingDuration(long end,Instant deadline){
        var service=Duration.ofNanos(end-System.nanoTime());var job=Duration.between(clock.instant(),deadline);
        if(job.isNegative() || job.isZero() || service.isNegative() || service.isZero())throw new IllegalStateException("Plazo OCR agotado");
        return job.compareTo(service)<0?job:service;
    }
}
