import com.amazonaws.services.lambda.runtime.*;
import com.pasoclaro.api.config.StreamLambdaHandler;
import java.io.*;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.json.JsonMapper;
public class ZipStartupSmoke {
    public static void main(String[] args) throws Exception {
        System.setProperty("pasoclaro.table-name","unused-zip-smoke");
        System.setProperty("pasoclaro.bucket-name","unused-zip-smoke");
        System.setProperty("pasoclaro.frontend-origin","https://example.test");
        String event="""
          {"version":"2.0","routeKey":"$default","rawPath":"/actuator/health","rawQueryString":"",
           "headers":{"host":"localhost"},"isBase64Encoded":false,
           "requestContext":{"accountId":"000000000000","apiId":"local","domainName":"localhost",
           "domainPrefix":"localhost","requestId":"zip-smoke","stage":"$default","timeEpoch":0,
           "http":{"method":"GET","path":"/actuator/health","protocol":"HTTP/1.1","sourceIp":"127.0.0.1","userAgent":"Zip-Smoke"}}}
          """;
        Context context=new Context() {
            public String getAwsRequestId(){return "zip-smoke";}
            public String getLogGroupName(){return "local";}
            public String getLogStreamName(){return "local";}
            public String getFunctionName(){return "zip-smoke";}
            public String getFunctionVersion(){return "local";}
            public String getInvokedFunctionArn(){return "local";}
            public CognitoIdentity getIdentity(){return null;}
            public ClientContext getClientContext(){return null;}
            public int getRemainingTimeInMillis(){return 30000;}
            public int getMemoryLimitInMB(){return 1024;}
            public LambdaLogger getLogger(){return new LambdaLogger(){
                public void log(String message){}
                public void log(byte[] message){}
            };}
        };
        var output=new ByteArrayOutputStream();
        new StreamLambdaHandler().handleRequest(new ByteArrayInputStream(event.getBytes(StandardCharsets.UTF_8)),output,context);
        var result=JsonMapper.builder().build().readValue(output.toByteArray(),java.util.Map.class);
        if(((Number)result.get("statusCode")).intValue()!=200 || !String.valueOf(result.get("body")).contains("UP"))
            throw new IllegalStateException("El ZIP Lambda no inició correctamente.");
        System.out.println("PASS: production ZIP starts with lambda profile and no Tomcat/test classpath.");
    }
}
