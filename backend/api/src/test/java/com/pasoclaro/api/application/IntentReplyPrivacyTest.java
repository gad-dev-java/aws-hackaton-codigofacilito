package com.pasoclaro.api.application;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class IntentReplyPrivacyTest {
    @Test void diagnosticRepresentationDoesNotExposeRememberedAuthorization(){
        var reply=new IntentSupport.Reply(201,"{policy:FICTIONAL_POLICY,x-amz-security-token:FICTIONAL_TOKEN}",true);
        assertThat(reply.toString()).contains("201","true").doesNotContain("FICTIONAL_POLICY","FICTIONAL_TOKEN","security-token","policy");
    }
}
