package com.pasoclaro.worker.application;

import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.S3EventNotificationRecord;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Validates notification provenance and decodes exactly once; never logs an event body. */
public final class DocumentEventParser {
    private static final String UUID_PART="[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern PATH=Pattern.compile("^uploads/("+UUID_PART+")/("+UUID_PART+")/original\\.(pdf|jpg|png)$");
    private final String bucket,region;
    public DocumentEventParser(String bucket,String region){this.bucket=Objects.requireNonNull(bucket);this.region=Objects.requireNonNull(region);}
    public record Event(UUID sessionId,UUID documentId,String key,String versionId,long sizeBytes){
        @Override public String toString(){return "DocumentEvent[documentId="+documentId+"]";}
    }
    public Optional<Event> parse(S3EventNotificationRecord record){
        try{
            if(record==null || !"aws:s3".equals(record.getEventSource()) || record.getEventVersion()==null
                    || !record.getEventVersion().matches("2\\.[0-9]+") || !region.equals(record.getAwsRegion())
                    || record.getEventName()==null || !record.getEventName().startsWith("ObjectCreated:")
                    || !bucket.equals(record.getS3().getBucket().getName()))return Optional.empty();
            var object=record.getS3().getObject();
            String version=object.getVersionId();
            if(version==null || version.isBlank() || "null".equals(version) || version.length()>1024
                    || version.codePoints().anyMatch(Character::isISOControl) || object.getSizeAsLong()==null || object.getSizeAsLong()<0)return Optional.empty();
            String key=URLDecoder.decode(object.getKey(),StandardCharsets.UTF_8);
            var match=PATH.matcher(key);
            if(!match.matches())return Optional.empty();
            return Optional.of(new Event(UUID.fromString(match.group(1)),UUID.fromString(match.group(2)),key,version,object.getSizeAsLong()));
        }catch(IllegalArgumentException | NullPointerException invalid){return Optional.empty();}
    }
}
