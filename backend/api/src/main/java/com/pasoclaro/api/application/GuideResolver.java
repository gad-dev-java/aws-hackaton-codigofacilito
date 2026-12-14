package com.pasoclaro.api.application;

import com.pasoclaro.api.config.DemoProperties;
import com.pasoclaro.api.persistence.DocumentRepository;
import com.pasoclaro.api.storage.*;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.*;
import com.pasoclaro.common.session.Session;
import java.io.*;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
@Component
public class GuideResolver {
    private final TemplateRepository templates;private final RecognitionProfileRepository profiles;
    private final DocumentRepository documents;private final PrivateObjectStore objects;private final String contextHash;
    private final JsonMapper strict=JsonMapper.builder(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    public GuideResolver(TemplateRepository templates,RecognitionProfileRepository profiles,DocumentRepository documents,
            PrivateObjectStore objects,DemoProperties config){
        this.templates=templates;this.profiles=profiles;this.documents=documents;this.objects=objects;
        var ai=config.ai();
        contextHash=GuideContextHasher.hash(List.of(templates.bytes("schema.json"),templates.bytes("recognition-profile.json"),
            resource("/prompts/"+ai.promptVersion()+".md"),resource("/contracts/bedrock-guide.schema.json")),
            GuideContextHasher.parameters(config.aws().region(),ai.modelId(),ai.inferenceMode(),ai.promptVersion(),ai.maxOutputTokens(),
                ai.temperature(),ai.maxInputCharacters(),ai.explanationMaxCharacters(),ai.explanationMaxWords(),ai.maxGenerationAttempts()));
    }
    public String contextHash(){return contextHash;}
    private byte[] resource(String path){
        try(var input=getClass().getResourceAsStream(path)){
            if(input==null)throw new IllegalStateException("Falta recurso de guía");return input.readAllBytes();
        }catch(IOException error){throw new IllegalStateException("No se pudo leer el contexto de guía");}
    }
    private ApiException unavailable(){return ApiException.unavailable("DEPENDENCY_UNAVAILABLE");}
    private byte[] verified(String key,String version,String sha,int maximum){
        if(key==null || version==null || version.isBlank() || sha==null || !sha.matches("[a-f0-9]{64}"))throw unavailable();
        byte[] bytes=objects.readBounded(key,version,maximum);
        if(!ObjectHashes.sha256(bytes).equals(sha))throw unavailable();return bytes;
    }
    public PreparedGuide resolve(Session session){
        if(!session.guideReady())return new PreparedGuide(session.templateVersion(),session.guide()==null?"WAITING":session.guide().status(),
            null,session.activeDocument()==null?null:session.activeDocument().documentId(),List.of());
        try{
            var ref=session.guide();
            if("EXAMPLE".equals(session.inputMode())){
                String key=templates.assetPrefix()+"guide.json",sha=templates.template().assetHashes().get("guide.json");
                if(!key.equals(ref.objectKey()) || !sha.equals(ref.sha256()))throw unavailable();
                verified(key,ref.versionId(),sha,16384);
                return templates.guide();
            }
            var doc=documents.get(session.sessionId(),session.activeDocument().documentId()).orElseThrow(this::unavailable);
            if(!session.sessionId().equals(doc.sessionId()) || !session.activeDocument().documentId().equals(doc.documentId())
                    || doc.status()!=DocumentStatus.READY || !session.templateId().equals(doc.templateId())
                    || !session.templateVersion().equals(doc.templateVersion()) || !templates.pdfAssetHash().equals(doc.templateAssetHash())
                    || !profiles.hash().equals(doc.recognitionProfileHash()) || !contextHash.equals(doc.guideContextHash())
                    || !contextHash.equals(ref.contextHash()) || doc.original()==null || !doc.uploadKey().equals(doc.original().key())
                    || !doc.uploadKey().startsWith("uploads/"+session.sessionId()+"/"+doc.documentId()+"/")
                    || doc.original().sha256()==null || !doc.original().sha256().matches("[a-f0-9]{64}")
                    || doc.recognizedSources()==null || doc.recognizedSources().size()!=6)throw unavailable();
            String key="guides/"+contextHash+"/"+ref.sha256()+".json";
            if(!key.equals(ref.objectKey()))throw unavailable();
            byte[] bytes=verified(key,ref.versionId(),ref.sha256(),16384);
            var guide=new GeneratedGuideValidator().validate(strict.readValue(bytes,Object.class),templates.template().fields(),"end_turn");
            var items=new ArrayList<PreparedGuide.Item>();
            for(int i=0;i<6;i++){
                var source=doc.recognizedSources().get(i);var field=templates.template().fields().get(i);
                if(!field.id().equals(source.fieldId()) || !field.instruction().id().equals(source.instructionId())
                        || source.pageNumber()!=1 || !Double.isFinite(source.confidence()) || source.confidence()<profiles.profile().minWordConfidence()
                        || source.geometry().size()<4 || source.geometry().stream().anyMatch(p->!Double.isFinite(p.x()) || !Double.isFinite(p.y()) || p.x()<0 || p.x()>1 || p.y()<0 || p.y()>1)
                        || !KnownFormRecognizer.tokens(field.instruction().text()).equals(KnownFormRecognizer.tokens(source.text())))throw unavailable();
                items.add(new PreparedGuide.Item(field.id(),guide.items().get(i).explanation(),
                    new PreparedGuide.Source(source.instructionId(),source.text(),1,doc.documentId())));
            }
            return new PreparedGuide(session.templateVersion(),"READY","GENERATED",doc.documentId(),items);
        }catch(ApiException error){throw error;}
        catch(RuntimeException invalid){throw unavailable();}
    }
}
