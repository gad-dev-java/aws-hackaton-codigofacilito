package com.pasoclaro.api.storage;
import java.time.Instant;
public interface UploadAuthorizer {
    S3PostPolicySigner.Authorization authorize(String key,String contentType,long size,Instant sessionExpiry);
}
