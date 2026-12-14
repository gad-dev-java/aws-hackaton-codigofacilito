package com.pasoclaro.api.storage;
import com.pasoclaro.api.config.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.*;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class S3PostPolicySignerTest {
    final Instant now=Instant.parse("2026-12-13T18:00:00Z");
    static final String KEY="uploads/11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222/original.pdf";
    S3PostPolicySigner signer(Instant expiry){
        var config=mock(DemoProperties.class,RETURNS_DEEP_STUBS);
        when(config.aws().region()).thenReturn("us-east-2");
        when(config.storage().uploadMaxBytes()).thenReturn(5242880L);
        when(config.storage().uploadAuthorizationSeconds()).thenReturn(60);
        var credentials=AwsSessionCredentials.builder().accessKeyId("TEST_ACCESS").secretAccessKey("TEST_SECRET")
            .sessionToken("TEST_SESSION").expirationTime(expiry).build();
        return new S3PostPolicySigner(StaticCredentialsProvider.create(credentials),Clock.fixed(now,ZoneOffset.UTC),
            config,new RuntimeSettings(null,null,"private-fixture",null,null,false));
    }
    @Test void policyRequiresExactFieldsAndSizeAndUsesShortestValidity(){
        var signed=signer(now.plusSeconds(30)).authorize(KEY,"application/pdf",123,now.plusSeconds(50));
        assertThat(signed.expiresAt()).isEqualTo(now.plusSeconds(30));
        assertThat(signed.url()).isEqualTo("https://private-fixture.s3.us-east-2.amazonaws.com/");
        var json=JsonMapper.builder().build();
        var policy=json.readTree(Base64.getDecoder().decode(signed.fields().get("policy")));
        assertThat(policy.path("expiration").asText()).isEqualTo(signed.expiresAt().toString());
        for(var field:signed.fields().entrySet()){
            if(Set.of("policy","x-amz-signature").contains(field.getKey()))continue;
            assertThat(policy.path("conditions").toString()).contains(json.writeValueAsString(Map.of(field.getKey(),field.getValue())));
        }
        assertThat(policy.path("conditions").toString()).contains("[\"content-length-range\",123,123]");
        assertThat(signed.toString()).doesNotContain("TEST_SESSION","TEST_SECRET","policy");
        assertThat(signer(now.plusSeconds(500)).authorize(KEY,"application/pdf",123,now.plusSeconds(10)).expiresAt()).isEqualTo(now.plusSeconds(10));
    }
    @Test void invalidOrNearlyExpiredGrantsAreNeverIssued(){
        assertThatThrownBy(()->signer(now.plusSeconds(100)).authorize(KEY,"application/pdf",5242881,now.plusSeconds(100))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->signer(now.plusSeconds(1)).authorize(KEY,"application/pdf",100,now.plusSeconds(100))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->signer(now.plusSeconds(100)).authorize("exports/other.pdf","application/pdf",100,now.plusSeconds(100))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void officialAwsPostVectorMatches(){
        // Public fictitious AWS vector: https://docs.aws.amazon.com/AmazonS3/latest/developerguide/sigv4-post-example.html
        String policy="eyAiZXhwaXJhdGlvbiI6ICIyMDE1LTEyLTMwVDEyOjAwOjAwLjAwMFoiLA0KICAiY29uZGl0aW9ucyI6IFsNCiAgICB7ImJ1Y2tldCI6ICJzaWd2NGV4YW1wbGVidWNrZXQifSwNCiAgICBbInN0YXJ0cy13aXRoIiwgIiRrZXkiLCAidXNlci91c2VyMS8iXSwNCiAgICB7ImFjbCI6ICJwdWJsaWMtcmVhZCJ9LA0KICAgIHsic3VjY2Vzc19hY3Rpb25fcmVkaXJlY3QiOiAiaHR0cDovL3NpZ3Y0ZXhhbXBsZWJ1Y2tldC5zMy5hbWF6b25hd3MuY29tL3N1Y2Nlc3NmdWxfdXBsb2FkLmh0bWwifSwNCiAgICBbInN0YXJ0cy13aXRoIiwgIiRDb250ZW50LVR5cGUiLCAiaW1hZ2UvIl0sDQogICAgeyJ4LWFtei1tZXRhLXV1aWQiOiAiMTQzNjUxMjM2NTEyNzQifSwNCiAgICB7IngtYW16LXNlcnZlci1zaWRlLWVuY3J5cHRpb24iOiAiQUVTMjU2In0sDQogICAgWyJzdGFydHMtd2l0aCIsICIkeC1hbXotbWV0YS10YWciLCAiIl0sDQoNCiAgICB7IngtYW16LWNyZWRlbnRpYWwiOiAiQUtJQUlPU0ZPRE5ON0VYQU1QTEUvMjAxNTEyMjkvdXMtZWFzdC0xL3MzL2F3czRfcmVxdWVzdCJ9LA0KICAgIHsieC1hbXotYWxnb3JpdGhtIjogIkFXUzQtSE1BQy1TSEEyNTYifSwNCiAgICB7IngtYW16LWRhdGUiOiAiMjAxNTEyMjlUMDAwMDAwWiIgfQ0KICBdDQp9";
        assertThat(S3PostPolicySigner.signature("wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY","20151229","us-east-1",policy))
                .isEqualTo("8afdbf4008c03f22c2cd3cdb72e4afbb1f6a588f3255ac628749a66d7f09699e");
    }
}
