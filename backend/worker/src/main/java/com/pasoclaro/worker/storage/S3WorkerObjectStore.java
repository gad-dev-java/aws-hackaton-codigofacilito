package com.pasoclaro.worker.storage;
import com.pasoclaro.common.document.ObjectReference;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
@Component @Profile("lambda")
public class S3WorkerObjectStore implements WorkerObjectStore {
    private final S3Client s3;private final String bucket;
    public S3WorkerObjectStore(S3Client s3,@Value("${pasoclaro.bucket-name}") String bucket){this.s3=s3;this.bucket=bucket;}
    public Head head(ObjectReference ref){
        var info=s3.headObject(b->b.bucket(bucket).key(ref.key()).versionId(ref.versionId()));
        return new Head(info.versionId(),info.contentLength(),info.contentType(),info.metadata());
    }
    public byte[] readBounded(ObjectReference ref,int max){
        try(var stream=s3.getObject(b->b.bucket(bucket).key(ref.key()).versionId(ref.versionId()))){
            if(stream.response().contentLength()>max)throw new IllegalArgumentException("Objeto excede el límite");
            byte[] bytes=stream.readNBytes(max+1);
            if(bytes.length>max)throw new IllegalArgumentException("Objeto excede el límite");
            return bytes;
        }catch(IOException error){throw new IllegalStateException("No se pudo leer el objeto privado",error);}
    }
    public ObjectReference writeAnalysis(UUID session,UUID document,byte[] bytes){
        if(bytes.length>2*1024*1024)throw new IllegalArgumentException("Análisis demasiado grande");
        String hash=hash(bytes),key="analyses/"+session+"/"+document+"/"+hash+".json";
        var result=s3.putObject(b->b.bucket(bucket).key(key).contentType("application/json").serverSideEncryption("AES256"),
            RequestBody.fromBytes(bytes));
        return new ObjectReference(key,result.versionId(),hash,bytes.length);
    }
    public void deleteInputVersion(String key,String versionId){
        if(!key.matches("uploads/[a-f0-9-]{36}/[a-f0-9-]{36}/original\\.(pdf|jpg|png)")
                || versionId==null || versionId.isBlank() || "null".equals(versionId))throw new IllegalArgumentException("Referencia de entrada no válida");
        s3.deleteObject(b->b.bucket(bucket).key(key).versionId(versionId));
    }
    public void deleteAnalysis(ObjectReference ref){
        if(!ref.key().matches("analyses/[a-f0-9-]{36}/[a-f0-9-]{36}/[a-f0-9]{64}\\.json"))throw new IllegalArgumentException("Referencia de análisis no válida");
        s3.deleteObject(b->b.bucket(bucket).key(ref.key()).versionId(ref.versionId()));
    }
    public static String hash(byte[] bytes){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
}
