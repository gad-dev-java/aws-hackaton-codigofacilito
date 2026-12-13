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
    @Override public boolean deleteVersions(String prefix, Instant deadline) {
        if (!prefix.matches("exports/[0-9a-fA-F-]{36}/")) throw new IllegalArgumentException("Prefijo inválido");
        String keyMarker = null, versionMarker = null;
        do {
            if (!clock.instant().isBefore(deadline)) return false;
            final String key = keyMarker, version = versionMarker;
            var page = s3.listObjectVersions(b -> b.bucket(bucket).prefix(prefix)
                    .keyMarker(key).versionIdMarker(version).maxKeys(100));
            for (var item : page.versions()) {
                if (!clock.instant().isBefore(deadline)) return false;
                s3.deleteObject(b -> b.bucket(bucket).key(item.key()).versionId(item.versionId()));
            }
            for (var item : page.deleteMarkers()) {
                if (!clock.instant().isBefore(deadline)) return false;
                s3.deleteObject(b -> b.bucket(bucket).key(item.key()).versionId(item.versionId()));
            }
            keyMarker = page.isTruncated() ? page.nextKeyMarker() : null;
            versionMarker = page.nextVersionIdMarker();
        } while (keyMarker != null);
        return true;
    }
}
