package com.pasoclaro.worker.application;

import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.GuideCacheRepository;
import com.pasoclaro.worker.storage.GenericGuideStore;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.*;
@Service @Profile("lambda")
public class GuideGenerationService {
    public interface Waiter {long nanos();void pause(Duration duration) throws InterruptedException;}
    public static final class Failed extends RuntimeException {
        private final boolean retryable;
        public Failed(boolean retryable){super("No se pudo preparar la guía completa");this.retryable=retryable;}
        public boolean retryable(){return retryable;}
    }
    public record Result(GeneratedGuide guide,ObjectReference object,String contextHash,boolean cacheHit,GenericGuideCache.ModelUsage usage){
        @Override public String toString(){return "GuideResult[context="+contextHash+",cacheHit="+cacheHit+"]";}
    }
    private final GuideCacheRepository cache;private final GenericGuideStore store;private final BedrockGuideClient client;
    private final GuideResources resources;private final WorkerProperties config;private final Clock clock;
    private final Supplier<UUID> ids;private final Waiter waiter;private final GeneratedGuideCodec codec=new GeneratedGuideCodec();
    @Autowired
    public GuideGenerationService(GuideCacheRepository cache,GenericGuideStore store,BedrockGuideClient client,
            GuideResources resources,WorkerProperties config,Clock clock,Supplier<UUID> ids){
        this(cache,store,client,resources,config,clock,ids,new Waiter(){
            public long nanos(){return System.nanoTime();}
            public void pause(Duration d) throws InterruptedException {Thread.sleep(d);}
        });
    }
    public GuideGenerationService(GuideCacheRepository cache,GenericGuideStore store,BedrockGuideClient client,
            GuideResources resources,WorkerProperties config,Clock clock,Supplier<UUID> ids,Waiter waiter){
        this.cache=cache;this.store=store;this.client=client;this.resources=resources;this.config=config;this.clock=clock;this.ids=ids;this.waiter=waiter;
    }
    public Result generate(List<RecognizedSource> sources,Instant deadline,Runnable revalidate){
        if(sources.size()!=6)throw new Failed(false);
        for(int i=0;i<6;i++){
            var field=resources.template().fields().get(i);var source=sources.get(i);
            if(!field.id().equals(source.fieldId()) || !field.instruction().id().equals(source.instructionId())
                    || source.pageNumber()!=1 || source.confidence()<resources.profile().minWordConfidence()
                    || !Double.isFinite(source.confidence()) || !KnownFormRecognizer.tokens(source.text()).equals(KnownFormRecognizer.tokens(field.instruction().text())))
                throw new Failed(false);
        }
        revalidate.run();var identity=resources.identity();
        var existing=cache.get(identity);
        if(existing.isPresent() && "READY".equals(existing.get().status()))return cached(existing.get(),revalidate);
        String owner=ids.get().toString();
        if(!cache.acquire(identity,owner,config.ai().genericGuideCacheLeaseSeconds()))return waitForCache(deadline,revalidate);
        try{
            long end=waiter.nanos()+Duration.ofSeconds(config.limits().outbound().workerTotalDeadlineSecondsPerService()).toNanos();
            BedrockGuideClient.Result response=null;GeneratedGuide guide=null;
            for(int attempt=1;attempt<=config.ai().maxGenerationAttempts();attempt++){
                boolean retryable;
                try{
                    revalidate.run();
                    response=client.invoke(remaining(end,deadline),revalidate);
                    guide=codec.decode(response.text(),response.stopReason(),resources.template().fields());
                    break;
                }catch(GeneratedGuideValidator.Invalid invalid){
                    retryable=false;
                }catch(SdkServiceException error){
                    retryable=error.isThrottlingException() || error.statusCode()>=500;
                    if(!retryable)throw new Failed(false);
                }catch(SdkClientException network){
                    retryable=true;
                }
                if(attempt>=config.ai().maxGenerationAttempts())throw new Failed(retryable);
                Duration delay=Duration.ofMillis(config.limits().outbound().backoffBaseMilliseconds());
                if(remaining(end,deadline).compareTo(delay)<=0)throw new Failed(true);
                pause(delay);
            }
            if(guide==null || response==null)throw new Failed(false);
            revalidate.run();
            if(!deadline.isAfter(clock.instant()))throw new Failed(true);
            var object=store.put(resources.contextHash(),codec.encode(guide));
            try{
                if(cache.publish(identity,owner,object,response.usage()))
                    return new Result(guide,object,resources.contextHash(),false,response.usage());
            }catch(SdkServiceException | SdkClientException uncertain){
                // Fence any late conditional publication before deciding whether the object is orphaned.
                cache.release(identity,owner);
                var committed=cache.get(identity);
                if(committed.isPresent() && "READY".equals(committed.get().status())
                        && Objects.equals(committed.get().objectReference(),object))return cached(committed.get(),revalidate);
                store.delete(object);
                throw new Failed(true);
            }
            cache.release(identity,owner);
            var winner=cache.get(identity);
            if(winner.isEmpty() || !Objects.equals(winner.get().objectReference(),object))store.delete(object);
            if(winner.isPresent() && "READY".equals(winner.get().status()))return cached(winner.get(),revalidate);
            throw new Failed(true);
        }finally{cache.release(identity,owner);}
    }
    private Result cached(GenericGuideCache entry,Runnable revalidate){
        revalidate.run();
        if(entry.objectReference()==null)throw new Failed(false);
        byte[] bytes=store.read(resources.contextHash(),entry.objectReference());
        var guide=codec.decode(new String(bytes,StandardCharsets.UTF_8),"end_turn",resources.template().fields());
        revalidate.run();
        return new Result(guide,entry.objectReference(),resources.contextHash(),true,entry.modelUsage());
    }
    private Result waitForCache(Instant deadline,Runnable revalidate){
        long end=waiter.nanos()+Duration.ofSeconds(config.ai().genericGuideCacheWaitSeconds()).toNanos();
        while(waiter.nanos()<end && deadline.isAfter(clock.instant())){
            revalidate.run();
            var entry=cache.get(resources.identity(),remaining(end,deadline));
            if(entry.isPresent() && "READY".equals(entry.get().status()))return cached(entry.get(),revalidate);
            Duration remaining=remaining(end,deadline);
            pause(remaining.compareTo(Duration.ofSeconds(2))<0?remaining:Duration.ofSeconds(2));
        }
        throw new Failed(true);
    }
    private Duration remaining(long end,Instant deadline){
        var nanos=Duration.ofNanos(end-waiter.nanos());var job=Duration.between(clock.instant(),deadline);
        if(nanos.isNegative() || nanos.isZero() || job.isNegative() || job.isZero())throw new Failed(true);
        return nanos.compareTo(job)<0?nanos:job;
    }
    private void pause(Duration duration){
        try{waiter.pause(duration);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new Failed(true);}
    }
}
