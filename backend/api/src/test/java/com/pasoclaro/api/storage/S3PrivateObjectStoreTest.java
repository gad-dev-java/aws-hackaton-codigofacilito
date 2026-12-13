package com.pasoclaro.api.storage;
import com.pasoclaro.api.config.RuntimeSettings;
import java.time.Clock;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class S3PrivateObjectStoreTest {
    @Test void scopedListDistinguishesMissingKeysAndPreservesVersion() {
        var s3=mock(S3Client.class);
        var store=new S3PrivateObjectStore(s3,new RuntimeSettings(null,"sessions","private-test",null,"https://example.test",false),Clock.systemUTC());
        when(s3.listObjectsV2(org.mockito.ArgumentMatchers.<Consumer<ListObjectsV2Request.Builder>>any()))
                .thenReturn(ListObjectsV2Response.builder().build());
        assertThat(store.latest("exports/11111111-1111-4111-8111-111111111111/example.pdf")).isEmpty();
        verify(s3,never()).headObject(org.mockito.ArgumentMatchers.<Consumer<HeadObjectRequest.Builder>>any());
        String key="templates/taller-demo/v1/guide.json";
        when(s3.listObjectsV2(org.mockito.ArgumentMatchers.<Consumer<ListObjectsV2Request.Builder>>any()))
                .thenReturn(ListObjectsV2Response.builder().contents(S3Object.builder().key(key).build()).build());
        when(s3.headObject(org.mockito.ArgumentMatchers.<Consumer<HeadObjectRequest.Builder>>any()))
                .thenReturn(HeadObjectResponse.builder().versionId("version-1").contentLength(10L).metadata(Map.of("sha256","a".repeat(64))).build());
        var result=store.latest(key).orElseThrow();
        assertThat(result.versionId()).isEqualTo("version-1");
        assertThat(result.sha256()).isEqualTo("a".repeat(64));
    }
}
