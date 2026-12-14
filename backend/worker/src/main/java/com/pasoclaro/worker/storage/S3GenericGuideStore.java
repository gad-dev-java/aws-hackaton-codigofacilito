package com.pasoclaro.worker.storage;
import com.pasoclaro.common.document.ObjectReference;
import java.io.IOException;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
@Component @Profile("lambda")
public class S3GenericGuideStore implements GenericGuideStore {
    private final S3Client s3;private final String bucket;
    public S3GenericGuideStore(S3Client s3,@Value("${pasoclaro.bucket-name}") String bucket){this.s3=s3;this.bucket=bucket;}
    private void valid(String context,ObjectReference ref){
        if(!context.matches("[a-f0-9]{64}") || ref.sha256()==null || !ref.key().equals("guides/"+context+"/"+ref.sha256()+".json")
                || ref.sizeBytes()>16384)throw new IllegalArgumentException("Referencia genérica no válida");
    }
    public ObjectReference put(String context,byte[] bytes){
        if(!context.matches("[a-f0-9]{64}") || bytes.length>16384)throw new IllegalArgumentException("Guía demasiado grande");
        String sha=S3WorkerObjectStore.hash(bytes),key="guides/"+context+"/"+sha+".json";
        var result=s3.putObject(b->b.bucket(bucket).key(key).contentType("application/json").serverSideEncryption("AES256"),RequestBody.fromBytes(bytes));
        return new ObjectReference(key,result.versionId(),sha,bytes.length);
    }
    public byte[] read(String context,ObjectReference ref){
        valid(context,ref);
        try(var stream=s3.getObject(b->b.bucket(bucket).key(ref.key()).versionId(ref.versionId()))){
            if(!Objects.equals(stream.response().versionId(),ref.versionId()) || stream.response().contentLength()!=ref.sizeBytes())
                throw new IllegalStateException("La guía privada no coincide");
            byte[] bytes=stream.readNBytes(16385);
            if(bytes.length!=ref.sizeBytes() || !S3WorkerObjectStore.hash(bytes).equals(ref.sha256()))throw new IllegalStateException("La guía privada no coincide");
            return bytes;
        }catch(IOException error){throw new IllegalStateException("No se pudo leer la guía privada",error);}
    }
    public void delete(ObjectReference ref){
        if(!ref.key().matches("guides/[a-f0-9]{64}/[a-f0-9]{64}\\.json"))throw new IllegalArgumentException("Referencia genérica no válida");
        s3.deleteObject(b->b.bucket(bucket).key(ref.key()).versionId(ref.versionId()));
    }
}
