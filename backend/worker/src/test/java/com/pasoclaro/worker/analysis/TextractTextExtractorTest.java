package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.document.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.storage.WorkerObjectStore;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.textract.model.*;
import software.amazon.awssdk.core.exception.SdkClientException;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class TextractTextExtractorTest {
    Instant now=Instant.parse("2026-12-13T12:00:00Z");
    TextractClient client=mock(TextractClient.class);
    WorkerObjectStore store=mock(WorkerObjectStore.class);
    WorkerProperties config=mock(WorkerProperties.class,RETURNS_DEEP_STUBS);
    JsonMapper json=JsonMapper.builder().build();
    InputDocument document(){
        UUID session=UUID.randomUUID(),id=UUID.randomUUID();String key="uploads/"+session+"/"+id+"/original.pdf";
        return InputDocument.builder().sessionId(session).documentId(id).original(new ObjectReference(key,"bound-version","a".repeat(64),100))
            .deadlineAt(now.plusSeconds(90)).build();
    }
    TextractTextExtractor extractor(){
        when(config.limits().outbound().workerTotalDeadlineSecondsPerService()).thenReturn(22);
        when(config.limits().outbound().workerAttemptTimeoutSeconds()).thenReturn(10);
        when(config.limits().outbound().maxApplicationAttempts()).thenReturn(2);
        return new TextractTextExtractor(client,store,"private-fixture",config,json,Clock.fixed(now,ZoneOffset.UTC));
    }
    Geometry geometry(){
        return Geometry.builder().boundingBox(BoundingBox.builder().left(.1f).top(.2f).width(.5f).height(.1f).build())
            .polygon(Point.builder().x(.1f).y(.2f).build(),Point.builder().x(.6f).y(.2f).build(),
                Point.builder().x(.6f).y(.3f).build(),Point.builder().x(.1f).y(.3f).build()).build();
    }
    DetectDocumentTextResponse response(){
        var page=Block.builder().id("page").blockType(BlockType.PAGE).geometry(geometry())
            .relationships(Relationship.builder().type(RelationshipType.CHILD).ids("line").build()).build();
        var line=Block.builder().id("line").blockType(BlockType.LINE).text("Fuente ficticia").confidence(99f).geometry(geometry())
            .relationships(Relationship.builder().type(RelationshipType.CHILD).ids("word").build()).build();
        var word=Block.builder().id("word").blockType(BlockType.WORD).text("Fuente").confidence(99f).geometry(geometry()).build();
        return DetectDocumentTextResponse.builder().blocks(page,line,word).documentMetadata(DocumentMetadata.builder().pages(1).build())
            .detectDocumentTextModelVersion("fixture").build();
    }
    @Test void usesBoundVersionAndRetainsPrivateGeometryAndRelations(){
        var doc=document();var revalidate=mock(Runnable.class);
        when(client.detectDocumentText(any(DetectDocumentTextRequest.class))).thenReturn(response());
        var ref=new ObjectReference("analyses/"+doc.sessionId()+"/"+doc.documentId()+"/fixture.json","analysis-version","b".repeat(64),100);
        when(store.writeAnalysis(eq(doc.sessionId()),eq(doc.documentId()),any())).thenReturn(ref);
        var result=extractor().extract(doc,revalidate);
        var request=ArgumentCaptor.forClass(DetectDocumentTextRequest.class);verify(client).detectDocumentText(request.capture());
        assertThat(request.getValue().document().s3Object().version()).isEqualTo("bound-version");
        assertThat(request.getValue().document().s3Object().name()).isEqualTo(doc.original().key());
        assertThat(request.getValue().overrideConfiguration().orElseThrow().apiCallTimeout().orElseThrow()).isLessThanOrEqualTo(Duration.ofSeconds(22));
        assertThat(result.document().blocks().get(1).childIds()).containsExactly("word");
        assertThat(result.document().blocks().get(2).polygon()).hasSize(4);
        assertThat(result.document().blocks().get(2).page()).isEqualTo(1);
        assertThat(result.analysis()).isEqualTo(ref);
        assertThat(result.toString()).doesNotContain("Fuente","analyses/","bound-version");
        verify(revalidate,times(2)).run();
    }
    @Test void transientHasTwoAttemptsAndDeniedHasOnlyOne(){
        var ex=extractor();
        when(client.detectDocumentText(any(DetectDocumentTextRequest.class)))
            .thenThrow(TextractException.builder().statusCode(503).message("controlled").build()).thenReturn(response());
        ex.extract(document(),()->{});
        verify(client,times(2)).detectDocumentText(any(DetectDocumentTextRequest.class));
        reset(client);
        when(client.detectDocumentText(any(DetectDocumentTextRequest.class))).thenThrow(AccessDeniedException.builder().message("controlled").build());
        assertThatThrownBy(()->ex.extract(document(),()->{})).isInstanceOf(AccessDeniedException.class);
        verify(client).detectDocumentText(any(DetectDocumentTextRequest.class));
    }
    @Test void persistenceFailureDoesNotReinvokeOcrAndRevocationStopsBeforeCall(){
        var ex=extractor();
        when(client.detectDocumentText(any(DetectDocumentTextRequest.class))).thenReturn(response());
        when(store.writeAnalysis(any(),any(),any())).thenThrow(SdkClientException.create("controlled"));
        assertThatThrownBy(()->ex.extract(document(),()->{})).isInstanceOf(SdkClientException.class);
        verify(client).detectDocumentText(any(DetectDocumentTextRequest.class));
        clearInvocations(client);
        assertThatThrownBy(()->ex.extract(document(),()->{throw new IllegalStateException("revoked");})).hasMessage("revoked");
        verifyNoInteractions(client);
    }
    @Test void invalidPageOrRelationshipNeverWritesAnalysis(){
        var ex=extractor();
        when(client.detectDocumentText(any(DetectDocumentTextRequest.class))).thenReturn(response().toBuilder()
            .documentMetadata(DocumentMetadata.builder().pages(2).build()).build());
        assertThatThrownBy(()->ex.extract(document(),()->{})).isInstanceOfSatisfying(DocumentRejectedException.class,
            e->assertThat(e.code()).isEqualTo("MULTIPLE_PAGES"));
        verifyNoInteractions(store);
        var broken=response().toBuilder().blocks(response().blocks().getFirst(),response().blocks().getLast()).build();
        assertThatThrownBy(()->new OcrResultMapper().map(broken)).hasMessage("Relación OCR inválida");
    }
}
