package com.pasoclaro.worker.application;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.storage.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class NegativeCorpusTest {
    JsonMapper json=JsonMapper.builder().build();
    void preflight(String name,String code) throws Exception{
        byte[] bytes=Files.readAllBytes(Path.of("../../tests/fixtures/documents/"+name));
        String key="uploads/11111111-1111-4111-8111-111111111111/22222222-2222-4222-8222-222222222222/original.pdf";
        var ref=new ObjectReference(key,"test-version",null,bytes.length);
        var doc=InputDocument.builder().uploadKey(key).original(ref).declaredSizeBytes(bytes.length).contentType("application/pdf").build();
        var objects=mock(WorkerObjectStore.class);when(objects.head(ref)).thenReturn(new WorkerObjectStore.Head("test-version",bytes.length,"application/pdf",Map.of()));
        when(objects.readBounded(ref,5242880)).thenReturn(bytes);
        assertThatThrownBy(()->new DocumentPreflight(objects).verify(doc)).isInstanceOfSatisfying(DocumentRejectedException.class,e->assertThat(e.code()).isEqualTo(code));
    }
    @Test void pagesProtectionSizeMagicAndXfaRejectBeforeOcr() throws Exception{
        preflight("N02-exceso.pdf","FILE_TOO_LARGE");preflight("N03-dos-paginas.pdf","MULTIPLE_PAGES");
        preflight("N04-protegido.pdf","ENCRYPTED_PDF");preflight("extra/empty.pdf","EMPTY_FILE");
        preflight("extra/wrong-magic.pdf","UNSUPPORTED_FILE_TYPE");preflight("extra/xfa.pdf","UNSUPPORTED_FILE_TYPE");
    }
    @Test void legibleUnknownVersionOptionalityAndHoursFollowExactSourceRules() throws Exception{
        var profile=json.readValue(Files.readAllBytes(Path.of("../../templates/taller-demo/v1/recognition-profile.json")),RecognitionProfile.class);
        for(var item:Map.of("N05-otro-formulario.pdf","UNRECOGNIZED_FORM","N06-version-distinta.pdf","UNRECOGNIZED_FORM",
                "N09-apoyo-obligatorio.pdf","INCONSISTENT_FORM","N10-horario-alterado.pdf","INCONSISTENT_FORM").entrySet()){
            var ocr=ControlledOcrFixtures.fromReviewedPdf(Files.readAllBytes(Path.of("../../tests/fixtures/documents/"+item.getKey())));
            assertThatThrownBy(()->new KnownFormRecognizer().recognize(ocr,profile))
                .as(item.getKey()).isInstanceOfSatisfying(KnownFormRecognizer.Rejected.class,e->assertThat(e.code()).isEqualTo(item.getValue()));
        }
    }
    @Test void allSixteenFilesHaveRecordedChecksumsAndPhotographIsUnchanged() throws Exception{
        var manifest=json.readTree(Files.readAllBytes(Path.of("../../tests/fixtures/documents/manifest.json")));
        assertThat(manifest.get("documents").size()).isEqualTo(16);
        for(var doc:manifest.get("documents")){
            byte[] bytes=Files.readAllBytes(Path.of("../../"+doc.get("path").asText()));
            assertThat(S3WorkerObjectStore.hash(bytes)).as(doc.get("id").asText()).isEqualTo(doc.get("sha256").asText());
        }
        assertThat(S3WorkerObjectStore.hash(Files.readAllBytes(Path.of("../../tests/fixtures/documents/P05-foto-celular.jpg"))))
            .isEqualTo("98c474ef164e977aa0629279d60d4234db0b314a7ae4ca3af012c0bf86a9113e");
    }
}
