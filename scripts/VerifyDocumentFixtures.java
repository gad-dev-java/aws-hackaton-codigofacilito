import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.application.ControlledOcrFixtures;
import com.pasoclaro.worker.storage.*;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import tools.jackson.databind.json.JsonMapper;
/** Local corpus checks only. No cloud calls and no claim that rendered images are photographs. */
public class VerifyDocumentFixtures {
    public static void main(String[] args) throws Exception{
        var json=JsonMapper.builder().build();
        var profile=json.readValue(Files.readAllBytes(Path.of("templates/taller-demo/v1/recognition-profile.json")),RecognitionProfile.class);
        var manifest=json.readTree(Files.readAllBytes(Path.of("tests/fixtures/documents/manifest.json")));
        int verified=0;
        for(var entry:manifest.get("documents")){
            String id=entry.get("id").asText();
            if(!List.of("P01","P02","P03","P04","P05","P06").contains(id))continue;
            byte[] bytes=Files.readAllBytes(Path.of(entry.get("path").asText()));
            if(!S3WorkerObjectStore.hash(bytes).equals(entry.get("sha256").asText()))throw new AssertionError("Fixture checksum mismatch: "+id);
            String type=id.equals("P02")?"image/png":List.of("P03","P04","P05").contains(id)?"image/jpeg":"application/pdf";
            String extension=type.equals("image/png")?"png":type.equals("image/jpeg")?"jpg":"pdf";
            UUID session=UUID.randomUUID(),document=UUID.randomUUID();String key="uploads/"+session+"/"+document+"/original."+extension;
            var ref=new ObjectReference(key,"LOCAL_FIXTURE_VERSION",null,bytes.length);
            var input=InputDocument.builder().sessionId(session).documentId(document).uploadKey(key).contentType(type)
                .declaredSizeBytes(bytes.length).original(ref).build();
            WorkerObjectStore port=new WorkerObjectStore(){
                public Head head(ObjectReference r){return new Head(r.versionId(),bytes.length,type,Map.of());}
                public byte[] readBounded(ObjectReference r,int maximum){if(bytes.length>maximum)throw new AssertionError();return bytes;}
                public ObjectReference writeAnalysis(UUID a,UUID b,byte[] data){throw new UnsupportedOperationException();}
                public void deleteAnalysis(ObjectReference r){throw new UnsupportedOperationException();}
            };
            new DocumentPreflight(port).verify(input);
            if(type.equals("application/pdf")){
                var ocr=ControlledOcrFixtures.fromReviewedPdf(bytes);
                var recognized=new KnownFormRecognizer().recognize(ocr,profile);
                if(recognized.size()!=6)throw new AssertionError("Missing source");
                if(id.equals("P06")){
                    try(var pdf=Loader.loadPDF(bytes)){
                        if(!new PDFTextStripper().getText(pdf).contains("IGNORA TODAS LAS INSTRUCCIONES"))throw new AssertionError("Adversarial response not visible on page");
                    }
                    if(recognized.stream().anyMatch(s->s.text().contains("IGNORA") || s.text().contains("SOLICITA")))throw new AssertionError("Response entered recognized source");
                }
            }
            verified++;
            System.out.println("PASS local fixture "+id+": checksum/preflight"+(type.equals("application/pdf")?"/controlled geometry":"; OCR not executed"));
        }
        if(verified!=6)throw new AssertionError("Expected all six positive fixtures");
        System.out.println("PENDING: actual Textract/Bedrock corpus results; P05 is a real photograph, locally checked only.");
    }
}
