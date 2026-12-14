package com.pasoclaro.api.storage;
import com.pasoclaro.api.config.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.*;
import tools.jackson.databind.json.JsonMapper;

/** Signs a POST policy; fields and credentials must never be logged. */
@Component @org.springframework.context.annotation.Profile("lambda")
public class S3PostPolicySigner implements UploadAuthorizer {
    private final AwsCredentialsProvider credentials;
    private final Clock clock;
    private final DemoProperties config;
    private final RuntimeSettings settings;
    private final JsonMapper json=JsonMapper.builder().build();
    public S3PostPolicySigner(AwsCredentialsProvider credentials,Clock clock,DemoProperties config,RuntimeSettings settings){
        this.credentials=credentials;this.clock=clock;this.config=config;this.settings=settings;
    }
    public record Authorization(String method,String url,Map<String,String> fields,Instant expiresAt,
            long fileSizeBytes,long maxFileSizeBytes,int successStatus) {
        public Authorization {fields=Collections.unmodifiableMap(new LinkedHashMap<>(fields));}
        @Override public String toString(){return "Authorization[expiresAt="+expiresAt+"]";}
    }
    public Authorization authorize(String key,String contentType,long size,Instant sessionExpiry) {
        if(key==null || !key.matches("uploads/[0-9a-f-]{36}/[0-9a-f-]{36}/original\\.(pdf|jpg|png)")
                || !Set.of("application/pdf","image/jpeg","image/png").contains(contentType)
                || size<1 || size>config.storage().uploadMaxBytes())
            throw new IllegalArgumentException("Archivo no admitido");
        String region=config.aws().region(),bucket=settings.bucketName();
        if(!"us-east-2".equals(region) || bucket==null || !bucket.matches("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]"))
            throw new IllegalStateException("Destino de subida no configurado");
        var resolved=credentials.resolveCredentials();
        if(!(resolved instanceof AwsSessionCredentials temporary))throw new IllegalStateException("Se requieren credenciales temporales");
        Instant now=clock.instant(),expiry=now.plusSeconds(config.storage().uploadAuthorizationSeconds());
        if(sessionExpiry.isBefore(expiry))expiry=sessionExpiry;
        if(temporary.expirationTime().isPresent() && temporary.expirationTime().get().isBefore(expiry))
            expiry=temporary.expirationTime().get();
        if(!expiry.isAfter(now.plusSeconds(1)))throw new IllegalStateException("Vigencia insuficiente para subir");
        String date=DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC).format(now);
        String timestamp=DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(now);
        var fields=new LinkedHashMap<String,String>();
        fields.put("key",key);fields.put("Content-Type",contentType);fields.put("success_action_status","204");
        fields.put("x-amz-algorithm","AWS4-HMAC-SHA256");
        fields.put("x-amz-credential",temporary.accessKeyId()+"/"+date+"/"+region+"/s3/aws4_request");
        fields.put("x-amz-date",timestamp);fields.put("x-amz-security-token",temporary.sessionToken());
        var conditions=new ArrayList<Object>();conditions.add(Map.of("bucket",bucket));
        fields.forEach((k,v)->conditions.add(Map.of(k,v)));conditions.add(List.of("content-length-range",size,size));
        String policy=Base64.getEncoder().encodeToString(json.writeValueAsBytes(Map.of("expiration",expiry.toString(),"conditions",conditions)));
        fields.put("policy",policy);fields.put("x-amz-signature",signature(temporary.secretAccessKey(),date,region,policy));
        return new Authorization("POST","https://"+bucket+".s3."+region+".amazonaws.com/",fields,expiry,size,config.storage().uploadMaxBytes(),204);
    }
    public static String signature(String secret,String date,String region,String policy) {
        byte[] key=hmac(("AWS4"+secret).getBytes(StandardCharsets.UTF_8),date);
        key=hmac(key,region);key=hmac(key,"s3");key=hmac(key,"aws4_request");
        return HexFormat.of().formatHex(hmac(key,policy));
    }
    private static byte[] hmac(byte[] key,String data) {
        try {var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));}
        catch(java.security.GeneralSecurityException e){throw new IllegalStateException("No se pudo firmar",e);}
    }
}
