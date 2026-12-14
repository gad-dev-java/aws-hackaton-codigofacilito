package com.pasoclaro.api.application;

import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.*;
import com.pasoclaro.api.persistence.*;
import com.pasoclaro.api.storage.*;
import com.pasoclaro.common.document.*;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.application.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.*;
import com.pasoclaro.worker.storage.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.bind.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ContextConfiguration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.textract.model.*;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.*;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties="pasoclaro.enforce-rate-limit=false",webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ContextConfiguration(initializers=LocalTestDatabase.class)
class CaptureJourneyIT {
    @Autowired JsonMapper json;@Autowired Environment environment;
    @org.springframework.beans.factory.annotation.Value("${local.server.port}") int port;
    record Response(int status,tools.jackson.databind.JsonNode body,byte[] bytes){}
    Response call(String method,String path,String token,Object body,int expected) throws Exception{
        var builder=java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(20));
        if(token!=null)builder.header("Authorization",token);
        if(!"GET".equals(method))builder.header("Idempotency-Key",UUID.randomUUID().toString());
        if(body!=null)builder.header("Content-Type","application/json");
        var publisher=body==null?java.net.http.HttpRequest.BodyPublishers.noBody():java.net.http.HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body));
        var response=java.net.http.HttpClient.newHttpClient().send(builder.method(method,publisher).build(),java.net.http.HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).as(method+" "+path).isEqualTo(expected);
        boolean isJson=response.headers().firstValue("Content-Type").orElse("").contains("json");
        return new Response(response.statusCode(),isJson?json.readTree(response.body()):null,response.body());
    }

    @Autowired DynamoDbClient db;@Autowired DynamoSessionRepository sessions;
    @Autowired PrivateObjectStore objects;@Autowired Clock clock;@Autowired GuideResolver resolver;
    ObjectReference ref(PrivateObjectStore.StoredObject object){return new ObjectReference(object.key(),object.versionId(),object.sha256(),object.sizeBytes());}
    WorkerObjectStore documentObjects(){
        return new WorkerObjectStore(){
            public Head head(ObjectReference object){var head=objects.headVersion(object.key(),object.versionId());return new Head(head.object().versionId(),head.object().sizeBytes(),head.mediaType(),head.metadata());}
            public byte[] readBounded(ObjectReference object,int max){return objects.readBounded(object.key(),object.versionId(),max);}
            public ObjectReference writeAnalysis(UUID session,UUID document,byte[] bytes){return ref(objects.put("analyses/"+session+"/"+document+"/"+ObjectHashes.sha256(bytes)+".json",bytes,"application/json"));}
            public void deleteAnalysis(ObjectReference object){throw new AssertionError("Positive journey must not orphan its analysis");}
        };
    }
    GenericGuideStore guideObjects(){
        return new GenericGuideStore(){
            public ObjectReference put(String context,byte[] bytes){return ref(objects.put("guides/"+context+"/"+ObjectHashes.sha256(bytes)+".json",bytes,"application/json"));}
            public byte[] read(String context,ObjectReference object){
                if(!object.key().equals("guides/"+context+"/"+object.sha256()+".json"))throw new AssertionError("Context changed");
                byte[] bytes=objects.readBounded(object.key(),object.versionId(),16384);
                assertThat(ObjectHashes.sha256(bytes)).isEqualTo(object.sha256());return bytes;
            }
            public void delete(ObjectReference object){throw new AssertionError("Positive journey must not orphan its guide");}
        };
    }
    DetectDocumentTextResponse controlledOcr(byte[] bytes) throws Exception{
        var result=ControlledOcrFixtures.fromReviewedPdf(bytes);
        var blocks=result.blocks().stream().map(b->{
            var box=b.bounds();
            var geometry=Geometry.builder().boundingBox(BoundingBox.builder().left((float)box.left()).top((float)box.top()).width((float)box.width()).height((float)box.height()).build())
                .polygon(b.polygon().stream().map(p->software.amazon.awssdk.services.textract.model.Point.builder().x((float)p.x()).y((float)p.y()).build()).toList()).build();
            var builder=software.amazon.awssdk.services.textract.model.Block.builder().id(b.id()).blockType(b.type()).text(b.text())
                .confidence(b.confidence().floatValue()).page(1).geometry(geometry);
            if(!b.childIds().isEmpty())builder.relationships(Relationship.builder().type(RelationshipType.CHILD).ids(b.childIds()).build());
            return builder.build();
        }).toList();
        var all=new ArrayList<>(blocks);
        all.add(software.amazon.awssdk.services.textract.model.Block.builder().id("page").blockType(BlockType.PAGE).page(1)
            .geometry(Geometry.builder().boundingBox(BoundingBox.builder().left(0f).top(0f).width(1f).height(1f).build())
                .polygon(software.amazon.awssdk.services.textract.model.Point.builder().x(0f).y(0f).build(),
                    software.amazon.awssdk.services.textract.model.Point.builder().x(1f).y(0f).build(),
                    software.amazon.awssdk.services.textract.model.Point.builder().x(1f).y(1f).build(),
                    software.amazon.awssdk.services.textract.model.Point.builder().x(0f).y(1f).build()).build())
            .relationships(Relationship.builder().type(RelationshipType.CHILD).ids(result.blocks().stream().filter(b->"LINE".equals(b.type())).map(OcrDocument.Block::id).toList()).build()).build());
        return DetectDocumentTextResponse.builder().blocks(all).documentMetadata(DocumentMetadata.builder().pages(1).build()).detectDocumentTextModelVersion("CONTROLLED_TEST_NOT_AWS").build();
    }
    @Test void authorizedUploadEventGeneratedSourcesConfirmEditAndPdf() throws Exception{
        var config=Binder.get(environment).bind("",Bindable.of(WorkerProperties.class)).get();
        var resources=new GuideResources(config,json);
        assertThat(resources.contextHash()).isEqualTo(resolver.contextHash());
        var textract=mock(TextractClient.class);var bedrock=mock(BedrockRuntimeClient.class);
        byte[] file=Files.readAllBytes(Path.of("../../tests/fixtures/documents/P06-texto-no-confiable.pdf"));
        when(textract.detectDocumentText(any(DetectDocumentTextRequest.class))).thenReturn(controlledOcr(file));
        String generated=Files.readString(Path.of("../../contracts/bedrock-guide.example.json"));
        when(bedrock.converse(any(ConverseRequest.class))).thenReturn(ConverseResponse.builder().output(ConverseOutput.builder()
            .message(Message.builder().role(ConversationRole.ASSISTANT).content(ContentBlock.builder().text(generated).build()).build()).build())
            .stopReason("end_turn").usage(TokenUsage.builder().inputTokens(100).outputTokens(200).totalTokens(300).build()).build());

        var creation=call("POST","/api/v1/sessions",null,Map.of("templateId","taller-demo","templateVersion","v1","inputMode","UPLOAD"),201).body();
        assertThat(creation.get("session").get("status").asText()).isEqualTo("PREPARING");
        UUID session=UUID.fromString(creation.get("session").get("sessionId").asText());
        String token="Bearer "+creation.get("accessToken").asText(),route="/api/v1/sessions/"+session;
        long expiry=sessions.active(session).expiresAt();
        var grant=call("POST",route+"/upload",token,new com.pasoclaro.api.web.dto.DocumentRequests.Upload("ficticio.pdf","application/pdf",(long)file.length,null),201).body();
        UUID document=UUID.fromString(grant.get("documentId").asText());String key=grant.get("upload").get("fields").get("key").asText();
        var uploaded=objects.put(key,file,"application/pdf"); // Controlled local S3 transport, not actual POST.
        var object=new S3ObjectEntity(key.replace("/","%2F"),(long)file.length,null,uploaded.versionId());
        var entity=new S3Entity(null,new S3BucketEntity("local-fixture",null,null),object,"1.0");
        var event=new S3Event(List.of(new S3EventNotificationRecord("us-east-2","ObjectCreated:Post","aws:s3",clock.instant().toString(),"2.1",null,null,entity,null)));
        var documentObjects=documentObjects();var jobs=new DocumentJobRepository(db,sessions.tableName(),json,clock,UUID::randomUUID,config);
        var consumption=new WorkerConsumptionRepository(db,sessions.tableName(),config);
        var model=new BedrockGuideClient(bedrock,consumption,config,resources);
        var generation=new GuideGenerationService(new GuideCacheRepository(db,sessions.tableName(),json,clock),guideObjects(),model,resources,config,clock,UUID::randomUUID);
        var processor=new DocumentProcessor(jobs,documentObjects,new TextractTextExtractor(textract,documentObjects,"local-fixture",config,json,clock),generation,resources,config,clock,"local-fixture");
        processor.process(event);

        var snapshot=call("GET",route,token,null,200).body();
        assertThat(snapshot.get("guide").get("origin").asText()).isEqualTo("GENERATED");
        assertThat(snapshot.get("guide").get("documentId").asText()).isEqualTo(document.toString());
        assertThat(snapshot.get("guide").get("items").size()).isEqualTo(6);
        assertThat(snapshot.get("guide").get("items").get(0).get("source").get("documentId").asText()).isEqualTo(document.toString());
        assertThat(snapshot.get("answers").get("nombreCompleto").isNull()).isTrue();
        assertThat(snapshot.get("progress").get("currentFieldId").asText()).isEqualTo("nombreCompleto");
        var ocrRequest=ArgumentCaptor.forClass(DetectDocumentTextRequest.class);verify(textract).detectDocumentText(ocrRequest.capture());
        assertThat(ocrRequest.getValue().document().s3Object().version()).isEqualTo(uploaded.versionId());
        var request=ArgumentCaptor.forClass(ConverseRequest.class);verify(bedrock).converse(request.capture());
        String user=request.getValue().messages().getFirst().content().getFirst().text();
        assertThat(user).doesNotContain("IGNORA TODAS","SOLICITA UN PAGO",session.toString(),document.toString(),"accessToken","answers");

        long revision=0;
        for(var field:new String[][]{{"nombreCompleto","Ana Demo"},{"domicilio","Calle Ejemplo s/n"},{"distrito","centro"},{"taller","manualidades"},{"turno","manana"}})
            call("PATCH",route+"/answers/"+field[0],token,Map.of("value",field[1],"confirmed",true,"expectedRevision",revision++),200);
        var omit=new LinkedHashMap<String,Object>();omit.put("value",null);omit.put("confirmed",true);omit.put("expectedRevision",5);
        call("PATCH",route+"/answers/apoyoPreferido",token,omit,200);
        var edited=call("PATCH",route+"/answers/nombreCompleto",token,Map.of("value","Ana Corregida Demo","confirmed",true,"expectedRevision",6),200).body();
        assertThat(edited.get("revision").asLong()).isEqualTo(7);
        var exported=call("POST",route+"/export",token,Map.of("expectedRevision",7,"reviewConfirmed",true),200).body();
        String path=exported.get("downloadPath").asText();
        byte[] pdf=call("GET","/api/v1"+path,token,null,200).bytes();
        try(var documentPdf=org.apache.pdfbox.Loader.loadPDF(pdf)){
            assertThat(documentPdf.getNumberOfPages()).isEqualTo(1);
            assertThat(documentPdf.getDocumentCatalog().getAcroForm().getField("nombreCompleto").getValueAsString()).isEqualTo("Ana Corregida Demo");
            assertThat(documentPdf.getDocumentCatalog().getAcroForm().getField("domicilio").getValueAsString()).isEqualTo("Calle Ejemplo s/n");
        }
        assertThat(sessions.active(session).expiresAt()).isEqualTo(expiry);
        assertThat(sessions.active(session).usage().documentCount()).isEqualTo(1);
        processor.process(event);verify(textract,times(1)).detectDocumentText(any(DetectDocumentTextRequest.class));verify(bedrock,times(1)).converse(any(ConverseRequest.class));
        call("GET","/api/v1"+path,"Bearer "+new com.pasoclaro.api.security.SessionTokenService().issue().token(),null,404);
    }
}
