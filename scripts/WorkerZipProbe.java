import com.amazonaws.services.lambda.runtime.*;
import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.pasoclaro.worker.WorkerApplication;
import com.pasoclaro.worker.application.DocumentJobHandler;
import java.io.*;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.cloud.function.adapter.aws.FunctionInvoker;

/** Local-only probe; this class is never packaged in the deployed worker. */
public class WorkerZipProbe {
    static final List<S3Event> seen=new ArrayList<>();
    @Configuration
    @EnableAutoConfiguration
    @Import(WorkerApplication.class)
    public static class ProbeBootstrap {
        @Bean DocumentJobHandler probeHandler(){return event->seen.add(event);}
    }
    public static void main(String[] args) throws Exception {
        System.setProperty("MAIN_CLASS",ProbeBootstrap.class.getName());
        System.setProperty("spring.profiles.active","local-test");
        System.setProperty("spring.cloud.function.definition","processDocument");
        var actual=Path.of(WorkerApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
        if(!actual.equals(Path.of(args[1]).toRealPath()))throw new AssertionError("Worker not loaded from extracted ZIP");
        var handler=new FunctionInvoker("processDocument");
        Context context=(Context)Proxy.newProxyInstance(Context.class.getClassLoader(),new Class<?>[]{Context.class},
            (p,m,a)->switch(m.getName()){
                case "getRemainingTimeInMillis" -> 90000;
                case "getMemoryLimitInMB" -> 1024;
                case "getLogger" -> new LambdaLogger(){public void log(String s){}public void log(byte[] b){}};
                case "getAwsRequestId" -> "11111111-1111-4111-8111-111111111111";
                default -> null;
            });
        String input=Files.readString(Path.of(args[0]));
        handler.handleRequest(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),new ByteArrayOutputStream(),context);
        if(seen.size()!=1)throw new AssertionError("Missing S3 POST");
        var object=seen.getFirst().getRecords().getFirst().getS3().getObject();
        if(!"FICTIONAL_VERSION_NOT_A_RESOURCE".equals(object.getVersionId()) || !object.getKey().contains("%2F"))
            throw new AssertionError("S3 VersionId/key lost");
        String copy=input.replace("ObjectCreated:Post","ObjectCreated:Copy");
        handler.handleRequest(new ByteArrayInputStream(copy.getBytes(StandardCharsets.UTF_8)),new ByteArrayOutputStream(),context);
        if(seen.size()!=2 || !"ObjectCreated:Copy".equals(seen.get(1).getRecords().getFirst().getEventName()))
            throw new AssertionError("Missing Copy");
        handler.handleRequest(new ByteArrayInputStream("{\"Service\":\"Amazon S3\",\"Event\":\"s3:TestEvent\"}".getBytes(StandardCharsets.UTF_8)),new ByteArrayOutputStream(),context);
        if(seen.size()!=2)throw new AssertionError("TestEvent must not process document");
        System.out.println("PASS: ZIP runtime, S3 Post/Copy, escaped key, VersionId and ignored TestEvent");
        System.exit(0);
    }
}
