package com.pasoclaro.api.application;
import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.persistence.DocumentRepository;
import com.pasoclaro.api.storage.*;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.common.session.Session;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class GuideResolverTest {
    JsonMapper json=JsonMapper.builder().build();TemplateRepository templates=new TemplateRepository(json);
    RecognitionProfileRepository profile=new RecognitionProfileRepository(templates,json);
    DocumentRepository documents=mock(DocumentRepository.class);PrivateObjectStore objects=mock(PrivateObjectStore.class);
    GuideResolver resolver;
    InputDocument doc;Session session;byte[] bytes;String objectKey;
    GuideResolverTest() throws Exception{
        var config=mock(DemoProperties.class,RETURNS_DEEP_STUBS);
        when(config.aws().region()).thenReturn("us-east-2");when(config.ai().modelId()).thenReturn("amazon.nova-lite-v1:0");
        when(config.ai().inferenceMode()).thenReturn("IN_REGION_ON_DEMAND");when(config.ai().promptVersion()).thenReturn("guia-formulario-v1");
        when(config.ai().maxOutputTokens()).thenReturn(1500);when(config.ai().maxInputCharacters()).thenReturn(12000);
        when(config.ai().explanationMaxCharacters()).thenReturn(280);when(config.ai().explanationMaxWords()).thenReturn(50);
        when(config.ai().maxGenerationAttempts()).thenReturn(2);
        resolver=new GuideResolver(templates,profile,documents,objects,config);
        UUID id=UUID.randomUUID(),document=UUID.randomUUID();Instant now=Instant.parse("2026-12-13T12:00:00Z");
        var sources=templates.template().fields().stream().map(f->new RecognizedSource(f.id(),f.instruction().id(),f.instruction().text(),1,
            List.of(new RecognizedSource.Point(.1,.1),new RecognizedSource.Point(.8,.1),new RecognizedSource.Point(.8,.2),new RecognizedSource.Point(.1,.2)),99)).toList();
        String key="uploads/"+id+"/"+document+"/original.pdf";
        doc=InputDocument.builder().sessionId(id).documentId(document).templateId("taller-demo").templateVersion("v1")
            .templateAssetHash(templates.pdfAssetHash()).recognitionProfileHash(profile.hash()).uploadKey(key).fileName("demo.pdf")
            .contentType("application/pdf").declaredSizeBytes(100).original(new ObjectReference(key,"source-version","a".repeat(64),100))
            .status(DocumentStatus.READY).recognizedSources(sources).guideContextHash(resolver.contextHash()).createdAt(now).updatedAt(now).build();
        bytes=Files.readAllBytes(Path.of("../../contracts/bedrock-guide.example.json"));String sha=ObjectHashes.sha256(bytes);
        objectKey="guides/"+resolver.contextHash()+"/"+sha+".json";
        session=Session.builder().sessionId(id).templateId("taller-demo").templateVersion("v1").inputMode("UPLOAD").activeDocument(doc.summary())
            .guide(new PreparedGuide.Reference("READY","GENERATED",objectKey,"guide-version",sha,document,resolver.contextHash())).build();
        when(documents.get(id,document)).thenAnswer(x->Optional.of(doc));
        when(objects.readBounded(objectKey,"guide-version",16384)).thenAnswer(x->bytes);
    }
    @Test void generatedGuideUsesRecognizedSourcesFromCurrentDocument(){
        var guide=resolver.resolve(session);
        assertThat(guide.origin()).isEqualTo("GENERATED");assertThat(guide.items()).hasSize(6);
        for(var item:guide.items()){
            assertThat(item.source().documentId()).isEqualTo(doc.documentId());
            assertThat(item.source().text()).isEqualTo(doc.recognizedSources().stream().filter(s->s.fieldId().equals(item.fieldId())).findFirst().orElseThrow().text());
        }
        verify(objects).readBounded(objectKey,"guide-version",16384);
    }
    @Test void preparedGuideUsesItsReferencedVersionAndCanonicalSources(){
        var ref=new PreparedGuide.Reference("READY","PREPARED",templates.assetPrefix()+"guide.json","prepared-version",
            templates.template().assetHashes().get("guide.json"),null);
        var example=session.toBuilder().inputMode("EXAMPLE").activeDocument(null).guide(ref).build();
        when(objects.readBounded(ref.objectKey(),ref.versionId(),16384)).thenReturn(templates.bytes("guide.json"));
        var guide=resolver.resolve(example);
        assertThat(guide.origin()).isEqualTo("PREPARED");
        assertThat(guide.items().stream().map(i->i.source().documentId())).containsOnlyNulls();
        verifyNoInteractions(documents);
    }
    @Test void waitingAndFailedNeverReadOldGuideOrDocument(){
        for(String status:List.of("WAITING","FAILED")){
            var pending=session.toBuilder().guide(new PreparedGuide.Reference(status,null,null,null,null,doc.documentId())).build();
            assertThat(resolver.resolve(pending).items()).isEmpty();assertThat(resolver.resolve(pending).origin()).isNull();
        }
        verifyNoInteractions(objects,documents);
    }
    void unavailable(Session snapshot){
        assertThatThrownBy(()->resolver.resolve(snapshot)).isInstanceOfSatisfying(ApiException.class,e->{assertThat(e.status()).isEqualTo(503);assertThat(e.code()).isEqualTo("DEPENDENCY_UNAVAILABLE");});
    }
    @Test void wrongHashContextOrDocumentCannotFallBackToPreparedGuide(){
        bytes="{}".getBytes();unavailable(session);
        bytes=templates.bytes("guide.json");unavailable(session);
        var ref=session.guide();
        unavailable(session.toBuilder().guide(new PreparedGuide.Reference("READY","GENERATED",ref.objectKey(),ref.versionId(),ref.sha256(),doc.documentId(),"b".repeat(64))).build());
        doc=doc.toBuilder().sessionId(UUID.randomUUID()).build();unavailable(session);
    }
    @Test void inventedOrMissingSourceFailsClosed(){
        doc=doc.toBuilder().recognizedSources(List.of()).build();unavailable(session);
        doc=doc.toBuilder().recognizedSources(templates.template().fields().stream().map(f->new RecognizedSource(f.id(),f.instruction().id(),"Adjunta DNI",1,List.of(),99)).toList()).build();
        unavailable(session);
    }
}
