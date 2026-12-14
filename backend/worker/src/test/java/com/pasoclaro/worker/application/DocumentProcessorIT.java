package com.pasoclaro.worker.application;
import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification.*;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.common.session.*;
import com.pasoclaro.worker.analysis.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.*;
import com.pasoclaro.worker.storage.*;
import java.net.URI;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import static com.pasoclaro.worker.persistence.WorkerValues.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties="spring.profiles.active=local-test")
class DocumentProcessorIT {
    @Autowired WorkerProperties config;@Autowired GuideResources resources;
    DynamoDbClient db;DocumentJobRepository jobs;String table;JsonMapper json=JsonMapper.builder().build();
    WorkerObjectStore objects;TextractTextExtractor ocr;GuideGenerationService generation;DocumentProcessor processor;
    GuideGenerationService.Result generated;
    Instant now=Instant.parse("2026-12-13T12:00:00Z");UUID session,document;InputDocument input;S3Event event;byte[] bytes;
    @BeforeEach void setup() throws Exception{
        db=DynamoDbClient.builder().region(Region.US_EAST_2).endpointOverride(URI.create("http://127.0.0.1:8000"))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("local","local"))).httpClient(UrlConnectionHttpClient.create()).build();
        table="pasoclaro-pipeline-test-"+UUID.randomUUID();
        db.createTable(b->b.tableName(table).billingMode(BillingMode.PAY_PER_REQUEST)
            .attributeDefinitions(AttributeDefinition.builder().attributeName("PK").attributeType(ScalarAttributeType.S).build(),
                AttributeDefinition.builder().attributeName("SK").attributeType(ScalarAttributeType.S).build())
            .keySchema(KeySchemaElement.builder().attributeName("PK").keyType(KeyType.HASH).build(),KeySchemaElement.builder().attributeName("SK").keyType(KeyType.RANGE).build()));
        db.putItem(b->b.tableName(table).item(Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS"),"enabled",value(true))));
        Clock clock=mock(Clock.class);when(clock.instant()).thenAnswer(call->now);jobs=new DocumentJobRepository(db,table,json,clock,UUID::randomUUID,config);
        objects=mock(WorkerObjectStore.class);ocr=mock(TextractTextExtractor.class);generation=mock(GuideGenerationService.class);
        processor=new DocumentProcessor(jobs,objects,ocr,generation,resources,config,clock,"private-fixture");
        session=UUID.randomUUID();document=UUID.randomUUID();bytes=Files.readAllBytes(Path.of("../../templates/taller-demo/v1/form.pdf"));
        String key="uploads/"+session+"/"+document+"/original.pdf";
        input=InputDocument.builder().sessionId(session).documentId(document).templateId("taller-demo").templateVersion("v1").fileName("demo.pdf")
            .templateAssetHash(resources.assetHash()).recognitionProfileHash(resources.profileHash()).contentType("application/pdf").declaredSizeBytes(bytes.length)
            .uploadKey(key).uploadExpiresAt(now.plusSeconds(60)).dispatch("NONE").status(DocumentStatus.AWAITING_UPLOAD)
            .createdAt(now).updatedAt(now).deadlineAt(now.plusSeconds(300)).expiresAt(now.plusSeconds(86400).getEpochSecond()).build();
        var answers=new LinkedHashMap<String,Answer>();for(String field:FormField.IDS)answers.put(field,null);
        answers.put("nombreCompleto",new Answer("nombreCompleto","Ana Demo","Ana Demo",true,1,now));
        var export=new Export(UUID.randomUUID(),1,"exports/"+session+"/previous.pdf","pdf-version",100,"c".repeat(64),now,now.plusSeconds(86400),"READY",resources.assetHash());
        var meta=Session.builder().sessionId(session).accessState("ACTIVE").tokenHash("fictional-token-hash").createdAt(now).updatedAt(now).expiresAt(input.expiresAt())
            .templateId("taller-demo").templateVersion("v1").inputMode("UPLOAD").activeDocument(input.summary())
            .guide(new PreparedGuide.Reference("WAITING",null,null,null,null,document)).revision(1).stateVersion(0L).answers(answers)
            .usage(new Session.Usage(1,1,1)).export(export).currentStep("PREPARATION").build();
        put("META",meta);put("DOC#"+document,input);
        var object=new S3ObjectEntity(key.replace("/","%2F"),(long)bytes.length,null,"bound-version");
        var entity=new S3Entity(null,new S3BucketEntity("private-fixture",null,null),object,"1.0");
        event=new S3Event(List.of(new S3EventNotificationRecord("us-east-2","ObjectCreated:Post","aws:s3",now.toString(),"2.1",null,null,entity,null)));
        when(objects.head(any())).thenReturn(new WorkerObjectStore.Head("bound-version",bytes.length,"application/pdf",Map.of()));
        when(objects.readBounded(any(),eq(5242880))).thenReturn(bytes);
        byte[] analysisBytes=json.writeValueAsBytes(ControlledOcrFixtures.fromReviewedPdf(bytes));String analysisHash=S3WorkerObjectStore.hash(analysisBytes);
        var analysis=new ObjectReference("analyses/"+session+"/"+document+"/"+analysisHash+".json","analysis-version",analysisHash,analysisBytes.length);
        when(objects.readBounded(analysis,2097152)).thenReturn(analysisBytes);
        when(ocr.extract(any(),any())).thenAnswer(call->{((Runnable)call.getArgument(1)).run();return new TextractTextExtractor.Extracted(ControlledOcrFixtures.fromReviewedPdf(bytes),analysis);});
        var guide=new GeneratedGuideCodec().decode(Files.readString(Path.of("../../contracts/bedrock-guide.example.json")),"end_turn",resources.template().fields());
        var guideObject=new ObjectReference("guides/"+resources.contextHash()+"/"+"e".repeat(64)+".json","guide-version","e".repeat(64),100);
        generated=new GuideGenerationService.Result(guide,guideObject,resources.contextHash(),false,new GenericGuideCache.ModelUsage(10,20,30));
        when(generation.generate(anyList(),any(),any())).thenReturn(generated);
    }
    @AfterEach void cleanup(){db.deleteTable(b->b.tableName(table));db.close();}
    void put(String sort,Object value){
        var row=new LinkedHashMap<>(attributeMap(json.convertValue(value,new TypeReference<Map<String,Object>>(){})));
        row.putAll(DocumentJobRepository.key(session,sort));db.putItem(b->b.tableName(table).item(row));
    }
    @Test void completePipelinePublishesMatchingSourcesAndPreservesConfirmedState(){
        var before=jobs.raw(session,"META");processor.process(event);
        var doc=jobs.document(session,document);var after=jobs.raw(session,"META");
        assertThat(doc.status()).isEqualTo(DocumentStatus.READY);
        assertThat(doc.original().versionId()).isEqualTo("bound-version");
        assertThat(doc.original().sha256()).isEqualTo(S3WorkerObjectStore.hash(bytes));
        assertThat(doc.recognizedSources()).hasSize(6);assertThat(doc.leaseOwner()).isNull();
        for(String field:List.of("answers","revision","usage","expiresAt","tokenHash","export"))assertThat(after.get(field)).isEqualTo(before.get(field));
        assertThat(after.get("guide").m().get("origin").s()).isEqualTo("GENERATED");
        assertThat(after.get("guide").m().get("documentId").s()).isEqualTo(document.toString());
        assertThat(after.get("stateVersion").n()).isEqualTo("5");
        assertThat(after.get("currentStep").s()).isEqualTo("RESULT"); // Existing matching PDF can be reused.
        processor.process(event);
        verify(ocr).extract(any(),any());verify(generation).generate(anyList(),any(),any());
        var slot=db.getItem(b->b.tableName(table).key(Map.of("PK",value("CONTROL#WORKER"),"SK",value("SLOT#1")))).item();
        assertThat(slot).doesNotContainKey("owner");
    }
    @Test void invalidDocumentRejectsBeforeOcrOrModelAndKeepsAnswers(){
        var before=jobs.raw(session,"META");
        when(objects.readBounded(any(),anyInt())).thenReturn(new byte[bytes.length]);
        processor.process(event);
        assertThat(jobs.document(session,document).status()).isEqualTo(DocumentStatus.REJECTED);
        assertThat(jobs.document(session,document).problem().code()).isEqualTo("UNSUPPORTED_FILE_TYPE");
        assertThat(jobs.raw(session,"META").get("answers")).isEqualTo(before.get("answers"));
        verifyNoInteractions(ocr,generation);
    }
    @Test void newerDocumentDuringGenerationCannotBeReplacedByLateResult(){
        UUID replacement=UUID.randomUUID();
        when(generation.generate(anyList(),any(),any())).thenAnswer(call->{
            db.updateItem(b->b.tableName(table).key(DocumentJobRepository.key(session,"META"))
                .updateExpression("SET activeDocument.documentId=:new, stateVersion=stateVersion+:one")
                .expressionAttributeValues(Map.of(":new",value(replacement.toString()),":one",value(1))));
            return mock(GuideGenerationService.Result.class);
        });
        processor.process(event);
        assertThat(jobs.raw(session,"META").get("activeDocument").m().get("documentId").s()).isEqualTo(replacement.toString());
        assertThat(jobs.document(session,document).status()).isEqualTo(DocumentStatus.PREPARING_GUIDE);
        verify(objects).deleteAnalysis(any());
    }
    @Test void interruptionAfterConfirmedOcrReusesAnalysisWhenLeaseExpires(){
        when(generation.generate(anyList(),any(),any())).thenThrow(new AssertionError("controlled worker interruption")).thenReturn(generated);
        assertThatThrownBy(()->processor.process(event)).isInstanceOf(AssertionError.class);
        assertThat(jobs.document(session,document).status()).isEqualTo(DocumentStatus.PREPARING_GUIDE);
        now=now.plusSeconds(111);processor.process(event);
        assertThat(jobs.document(session,document).status()).isEqualTo(DocumentStatus.READY);
        verify(ocr).extract(any(),any());verify(generation,times(2)).generate(anyList(),any(),any());
    }

    @Test void lateInputAfterCompleteDowngradesMarkerAndDeletesExactVersionWithoutServices(){
        var before=jobs.raw(session,"META");String cutoff=now.plusSeconds(110).toString();
        db.updateItem(b->b.tableName(table).key(DocumentJobRepository.key(session,"META"))
            .updateExpression("SET accessState=:revoked, cleanupState=:complete, cleanupNotBefore=:cutoff, revokedAt=:at")
            .expressionAttributeValues(Map.of(":revoked",value("REVOKED"),":complete",value("COMPLETE"),":cutoff",value(cutoff),":at",value(now.toString()))));
        db.deleteItem(b->b.tableName(table).key(DocumentJobRepository.key(session,"DOC#"+document)));
        processor.process(event);
        var after=jobs.raw(session,"META");
        assertThat(after.get("cleanupState").s()).isEqualTo("PARTIAL");
        assertThat(after.get("cleanupNotBefore").s()).isEqualTo(cutoff);
        assertThat(after.get("expiresAt")).isEqualTo(before.get("expiresAt"));
        verify(objects).deleteInputVersion(input.uploadKey(),"bound-version");verifyNoInteractions(ocr,generation);
    }
    @Test void crossedAnalysisReferenceCannotBeResumedOrTriggerAnotherOcr(){
        put("DOC#"+document,input.toBuilder().analysis(new ObjectReference("analyses/"+UUID.randomUUID()+"/"+document+"/"+"a".repeat(64)+".json",
            "foreign-version","a".repeat(64),100)).build());
        processor.process(event);
        assertThat(jobs.document(session,document).status()).isEqualTo(DocumentStatus.FAILED);
        assertThat(jobs.document(session,document).problem().retryable()).isFalse();
        verifyNoInteractions(ocr,generation);
        verify(objects,never()).readBounded(argThat(ref->ref.key().startsWith("analyses/")),anyInt());
    }
    @Test void globalPausePreventsBindingAndAllOcrModelCallsWithoutDiscardingTheOriginal(){
        var before=jobs.raw(session,"META");
        db.updateItem(b->b.tableName(table).key(Map.of("PK",value("CONTROL#DEMO"),"SK",value("LIMITS")))
            .updateExpression("SET enabled=:no").expressionAttributeValues(Map.of(":no",value(false))));
        processor.process(event);
        assertThat(jobs.raw(session,"META")).isEqualTo(before);
        assertThat(jobs.document(session,document).original()).isNull();
        verifyNoInteractions(ocr,generation);
        verify(objects,never()).deleteInputVersion(anyString(),anyString());
    }
}
