package com.pasoclaro.api.storage;
import com.pasoclaro.api.config.*;
import java.time.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.*;
/** Local contract fixture: the URL cannot reach AWS. Actual transport requires a test harness. */
@Component @Profile("local")
public class LocalUploadAuthorizer implements UploadAuthorizer {
    private final Clock clock;
    private final DemoProperties config;
    public LocalUploadAuthorizer(Clock clock,DemoProperties config){this.clock=clock;this.config=config;}
    public S3PostPolicySigner.Authorization authorize(String key,String type,long size,Instant expiry){
        var credentials=AwsSessionCredentials.builder().accessKeyId("LOCAL_TEST").secretAccessKey("LOCAL_TEST")
                .sessionToken("LOCAL_TEST").expirationTime(clock.instant().plusSeconds(300)).build();
        var signer=new S3PostPolicySigner(StaticCredentialsProvider.create(credentials),clock,config,
                new RuntimeSettings(null,null,"local-fixture",null,null,false));
        var result=signer.authorize(key,type,size,expiry);
        return new S3PostPolicySigner.Authorization(result.method(),"https://uploads.pasoclaro.invalid/",result.fields(),
                result.expiresAt(),result.fileSizeBytes(),result.maxFileSizeBytes(),result.successStatus());
    }
}
