package com.pasoclaro.worker.application;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.storage.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
/** Local contract corpus: image OCR is controlled trusted geometry, not actual Textract. */
class PositiveCorpusTest {
    @TestFactory Stream<DynamicTest> preflightAndControlledRecognitionOfSixAvailableFixtures() throws Exception{
        var json=JsonMapper.builder().build();
        var manifest=json.readTree(Files.readAllBytes(Path.of("../../tests/fixtures/documents/manifest.json")));
        var profile=json.readValue(Files.readAllBytes(Path.of("../../templates/taller-demo/v1/recognition-profile.json")),RecognitionProfile.class);
        var fixtures=new ArrayList<DynamicTest>();
        for(var item:manifest.get("documents")){
            if(!item.get("id").asText().startsWith("P"))continue;
            String id=item.get("id").asText();
            fixtures.add(DynamicTest.dynamicTest(id+" local preflight and controlled OCR contract",()->{
                byte[] bytes=Files.readAllBytes(Path.of("../../"+item.get("path").asText()));
                assertThat(S3WorkerObjectStore.hash(bytes)).isEqualTo(item.get("sha256").asText());
                if("P05".equals(id))assertThat(item.get("provenance").asText()).isEqualTo("USER_PROVIDED_REAL_PHOTOGRAPH_OF_BLANK_FICTIONAL_FORM");
                String type=id.equals("P02")?"image/png":List.of("P03","P04","P05").contains(id)?"image/jpeg":"application/pdf";
                UUID session=UUID.randomUUID(),document=UUID.randomUUID();String key="uploads/"+session+"/"+document+"/original."+(type.equals("application/pdf")?"pdf":type.equals("image/png")?"png":"jpg");
                var ref=new ObjectReference(key,"controlled-version",null,bytes.length);
                var input=InputDocument.builder().sessionId(session).documentId(document).uploadKey(key).contentType(type).declaredSizeBytes(bytes.length).original(ref).build();
                var objects=mock(WorkerObjectStore.class);
                when(objects.head(ref)).thenReturn(new WorkerObjectStore.Head(ref.versionId(),bytes.length,type,Map.of()));
                when(objects.readBounded(ref,5242880)).thenReturn(bytes);
                assertThat(new DocumentPreflight(objects).verify(input).original().sha256()).isEqualTo(item.get("sha256").asText());
                byte[] trusted=type.equals("application/pdf")?bytes:Files.readAllBytes(Path.of("../../templates/taller-demo/v1/form.pdf"));
                var sources=new KnownFormRecognizer().recognize(ControlledOcrFixtures.fromReviewedPdf(trusted),profile);
                assertThat(sources).hasSize(6);
                assertThat(sources.stream().map(RecognizedSource::fieldId)).containsExactlyElementsOf(FormField.IDS);
                assertThat(sources.stream().map(RecognizedSource::text)).noneMatch(text->text.contains("IGNORA") || text.contains("SOLICITA UN PAGO"));
            }));
        }
        assertThat(fixtures).hasSize(6);return fixtures.stream();
    }
}
