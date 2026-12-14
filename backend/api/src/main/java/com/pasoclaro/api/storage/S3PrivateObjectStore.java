package com.pasoclaro.api.storage;

import com.pasoclaro.api.config.RuntimeSettings;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Component @Profile("lambda")
public class S3PrivateObjectStore implements PrivateObjectStore {
    private final S3Client s3;
    private final String bucket;
    private final Clock clock;
    public S3PrivateObjectStore(S3Client s3, RuntimeSettings settings, Clock clock) {
        this.s3 = s3; this.bucket = settings.bucketName(); this.clock = clock;
    }
    @Override public StoredObject put(String key, byte[] bytes, String mediaType) {
        String sha = ObjectHashes.sha256(bytes);
        var result = s3.putObject(b -> b.bucket(bucket).key(key).contentType(mediaType)
                .metadata(Map.of("sha256", sha)), RequestBody.fromBytes(bytes));
        if (result.versionId() == null || "null".equals(result.versionId()))
            throw new IllegalStateException("El bucket debe tener versionado");
        return new StoredObject(key, result.versionId(), sha, bytes.length);
    }
    @Override public byte[] read(String key, String versionId) {
        return s3.getObjectAsBytes(b -> b.bucket(bucket).key(key).versionId(versionId)).asByteArray();
    }
    @Override public Optional<StoredObject> latest(String key) {
        try {
            // A scoped ListBucket grant cannot guarantee 404 from HEAD for a missing key.
            var listing=s3.listObjectsV2(b->b.bucket(bucket).prefix(key).maxKeys(1));
            if(listing.contents().stream().noneMatch(item->item.key().equals(key)))return Optional.empty();
            var head = s3.headObject(b -> b.bucket(bucket).key(key));
            return Optional.of(new StoredObject(key, head.versionId(), head.metadata().get("sha256"), head.contentLength()));
        } catch (S3Exception e) { if (e.statusCode() == 404) return Optional.empty(); throw e; }
    }
    @Override public ObjectInfo headVersion(String key,String versionId) {
        if(versionId==null || versionId.isBlank())throw new IllegalArgumentException("Falta versión");
        var result=s3.headObject(b->b.bucket(bucket).key(key).versionId(versionId));
        return new ObjectInfo(new StoredObject(key,versionId,result.metadata().get("sha256"),result.contentLength()),
                result.contentType(),result.metadata());
    }
    @Override public byte[] readBounded(String key,String versionId,int maximum) {
        if(maximum<1)throw new IllegalArgumentException("Límite inválido");
        try(var input=s3.getObject(b->b.bucket(bucket).key(key).versionId(versionId))) {
            if(input.response().contentLength()>maximum)throw new IllegalArgumentException("Objeto demasiado grande");
            byte[] bytes=input.readNBytes(maximum+1);
            if(bytes.length>maximum)throw new IllegalArgumentException("Objeto demasiado grande");
            return bytes;
        } catch(java.io.IOException e){throw new IllegalStateException("Lectura privada interrumpida",e);}
    }
    private static final class CopyBudget{
        private final long end;
        CopyBudget(java.time.Duration duration){
            if(duration.isNegative() || duration.isZero())throw new IllegalArgumentException("Plazo de copia agotado");
            end=System.nanoTime()+duration.toNanos();
        }
        java.time.Duration remaining(){
            long left=end-System.nanoTime();if(left<=0)throw new IllegalStateException("Plazo de copia agotado");
            return java.time.Duration.ofNanos(left);
        }
    }
    private void validCopy(String source,String destination,String fingerprint){
        if(!source.matches("uploads/[0-9a-f-]{36}/[0-9a-f-]{36}/original\\.(pdf|jpg|png)")
                || !destination.matches("uploads/[0-9a-f-]{36}/[0-9a-f-]{36}/original\\.(pdf|jpg|png)")
                || !source.split("/")[1].equals(destination.split("/")[1])
                || fingerprint==null || !fingerprint.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Copia documental inválida");
    }
    private java.time.Duration attempt(java.time.Duration remaining){return remaining.compareTo(java.time.Duration.ofSeconds(6))<0?remaining:java.time.Duration.ofSeconds(6);}
    private ObjectInfo copyHead(String key,String version,CopyBudget budget){
        var time=budget.remaining();
        var head=s3.headObject(b->b.bucket(bucket).key(key).versionId(version).overrideConfiguration(o->o.apiCallTimeout(time).apiCallAttemptTimeout(attempt(time))));
        return new ObjectInfo(new StoredObject(key,head.versionId(),head.metadata().get("sha256"),head.contentLength()),head.contentType(),head.metadata());
    }
    private Optional<StoredObject> completedCopy(String source,String version,String destination,String fingerprint,CopyBudget budget){
        var time=budget.remaining();
        var listing=s3.listObjectsV2(b->b.bucket(bucket).prefix(destination).maxKeys(1)
            .overrideConfiguration(o->o.apiCallTimeout(time).apiCallAttemptTimeout(attempt(time))));
        if(listing.contents().stream().noneMatch(item->item.key().equals(destination)))return Optional.empty();
        var head=copyHead(destination,null,budget);
        if(!fingerprint.equals(head.metadata().get("copy-fingerprint")) || !version.equals(head.metadata().get("source-version")))
            throw new IllegalStateException("Destino de copia incompatible");
        return Optional.of(head.object());
    }
    @Override public Optional<StoredObject> completedCopy(String source,String version,String destination,String fingerprint,java.time.Duration duration){
        validCopy(source,destination,fingerprint);return completedCopy(source,version,destination,fingerprint,new CopyBudget(duration));
    }
    @Override public StoredObject copyVersion(String source,String version,String destination,String fingerprint){
        return copyVersion(source,version,destination,fingerprint,java.time.Duration.ofSeconds(18));
    }
    @Override public StoredObject copyVersion(String source,String version,String destination,String fingerprint,java.time.Duration duration){
        validCopy(source,destination,fingerprint);var budget=new CopyBudget(duration);
        var prior=completedCopy(source,version,destination,fingerprint,budget);if(prior.isPresent())return prior.get();
        var info=copyHead(source,version,budget);
        var metadata=new java.util.LinkedHashMap<>(info.metadata());
        metadata.put("copy-fingerprint",fingerprint);metadata.put("source-version",version);
        var time=budget.remaining();
        var copied=s3.copyObject(b->b.bucket(bucket).key(destination)
            .copySource(bucket+"/"+source+"?versionId="+java.net.URLEncoder.encode(version,java.nio.charset.StandardCharsets.UTF_8))
            .metadataDirective(software.amazon.awssdk.services.s3.model.MetadataDirective.REPLACE).metadata(metadata).contentType(info.mediaType())
            .overrideConfiguration(o->o.apiCallTimeout(time).apiCallAttemptTimeout(attempt(time))));
        if(copied.versionId()==null || "null".equals(copied.versionId()))throw new IllegalStateException("Falta versión de copia");
        return new StoredObject(destination,copied.versionId(),info.object().sha256(),info.object().sizeBytes());
    }
    @Override public boolean versionsEmpty(String prefix,com.pasoclaro.api.persistence.CleanupBudget budget){
        if(!prefix.matches("(exports|uploads|analyses)/[0-9a-fA-F-]{36}/"))throw new IllegalArgumentException("Prefijo inválido");
        String key=null,version=null;
        do{
            var left=budget.remaining();final String k=key,v=version;
            var page=s3.listObjectVersions(b->b.bucket(bucket).prefix(prefix).keyMarker(k).versionIdMarker(v).maxKeys(100)
                .overrideConfiguration(o->o.apiCallTimeout(left).apiCallAttemptTimeout(left)));
            if(!page.versions().isEmpty() || !page.deleteMarkers().isEmpty())return false;
            key=Boolean.TRUE.equals(page.isTruncated())?page.nextKeyMarker():null;version=page.nextVersionIdMarker();
        }while(key!=null);
        budget.remaining();return true;
    }
    @Override public boolean deleteVersions(String prefix,Instant deadline){
        return deleteVersions(prefix,new com.pasoclaro.api.persistence.CleanupBudget(clock,java.time.Duration.between(clock.instant(),deadline)));
    }
    @Override public boolean deleteVersions(String prefix,com.pasoclaro.api.persistence.CleanupBudget budget) {
        if (!prefix.matches("(exports|uploads|analyses)/[0-9a-fA-F-]{36}/")) throw new IllegalArgumentException("Prefijo inválido");
        String keyMarker = null, versionMarker = null;
        do {
            var remaining=budget.remaining();
            final String key = keyMarker, version = versionMarker;
            var page = s3.listObjectVersions(b -> b.bucket(bucket).prefix(prefix)
                    .keyMarker(key).versionIdMarker(version).maxKeys(100)
                    .overrideConfiguration(o->o.apiCallTimeout(remaining).apiCallAttemptTimeout(remaining)));
            for (var item : page.versions()) {
                var left=budget.remaining();
                s3.deleteObject(b -> b.bucket(bucket).key(item.key()).versionId(item.versionId())
                    .overrideConfiguration(o->o.apiCallTimeout(left).apiCallAttemptTimeout(left)));
            }
            for (var item : page.deleteMarkers()) {
                var left=budget.remaining();
                s3.deleteObject(b -> b.bucket(bucket).key(item.key()).versionId(item.versionId())
                    .overrideConfiguration(o->o.apiCallTimeout(left).apiCallAttemptTimeout(left)));
            }
            keyMarker = page.isTruncated() ? page.nextKeyMarker() : null;
            versionMarker = page.nextVersionIdMarker();
        } while (keyMarker != null);
        return true;
    }
}
