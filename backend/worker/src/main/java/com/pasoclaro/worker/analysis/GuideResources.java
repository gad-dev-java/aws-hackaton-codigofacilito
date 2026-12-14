package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.form.*;
import com.pasoclaro.worker.config.WorkerProperties;
import com.pasoclaro.worker.persistence.GuideCacheRepository;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
@Component
public class GuideResources {
    private final FormTemplateVersion template;private final RecognitionProfile profile;
    private final String profileHash,contextHash,system,user,outputSchema;
    private final WorkerProperties config;
    public GuideResources(WorkerProperties config,JsonMapper json){
        this.config=config;
        if(!"us-east-2".equals(config.aws().region()) || !"amazon.nova-lite-v1:0".equals(config.ai().modelId())
                || !"IN_REGION_ON_DEMAND".equals(config.ai().inferenceMode()) || !"guia-formulario-v1".equals(config.ai().promptVersion())
                || config.ai().maxOutputTokens()!=1500 || config.ai().temperature()!=0 || config.ai().maxGenerationAttempts()!=2)
            throw new IllegalStateException("Configuración de inferencia fuera del contexto revisado");
        byte[] schema=resource("/templates/taller-demo/v1/schema.json"),profileBytes=resource("/templates/taller-demo/v1/recognition-profile.json"),
            prompt=resource("/prompts/"+config.ai().promptVersion()+".md"),output=resource("/contracts/bedrock-guide.schema.json");
        template=json.readValue(schema,FormTemplateVersion.class);profile=json.readValue(profileBytes,RecognitionProfile.class);
        profileHash=com.pasoclaro.worker.storage.S3WorkerObjectStore.hash(profileBytes);
        if(!template.fields().stream().map(FormField::id).toList().equals(FormField.IDS)
                || !template.assetHashes().get("form.pdf").equals(profile.sourcePdfSha256())
                || !profile.fields().stream().map(RecognitionProfile.Field::instructionText).toList()
                    .equals(template.fields().stream().map(f->f.instruction().text()).toList()))throw new IllegalStateException("Recursos de guía incompatibles");
        outputSchema=new String(output,StandardCharsets.UTF_8);
        String full=new String(prompt,StandardCharsets.UTF_8);
        int start=full.indexOf("## System"),end=full.indexOf("## User");
        if(start<0 || end<=start)throw new IllegalStateException("Prompt sin secciones revisadas");
        system=full.substring(start+"## System".length(),end).strip()+"\nEsquema JSON requerido:\n"+outputSchema;
        var fields=template.fields().stream().map(f->Map.of("fieldId",f.id(),"instructionId",f.instruction().id(),
            "instructionText",f.instruction().text(),"required",f.required(),"options",f.options())).toList();
        user=json.writeValueAsString(Map.of("templateId",template.templateId(),"templateVersion",template.templateVersion(),"language","es","fields",fields));
        var parameters=GuideContextHasher.parameters(config.aws().region(),config.ai().modelId(),config.ai().inferenceMode(),config.ai().promptVersion(),
            config.ai().maxOutputTokens(),config.ai().temperature(),config.ai().maxInputCharacters(),config.ai().explanationMaxCharacters(),
            config.ai().explanationMaxWords(),config.ai().maxGenerationAttempts());
        contextHash=GuideContextHasher.hash(List.of(schema,profileBytes,prompt,output),parameters);
        if((system+user).codePointCount(0,system.length()+user.length())>config.ai().maxInputCharacters())throw new IllegalStateException("Prompt demasiado grande");
    }
    private byte[] resource(String path){
        try(var input=getClass().getResourceAsStream(path)){
            if(input==null)throw new IllegalStateException("Falta recurso de guía");
            return input.readAllBytes();
        }catch(IOException error){throw new IllegalStateException("No se pudo leer el recurso de guía");}
    }
    public FormTemplateVersion template(){return template;}
    public RecognitionProfile profile(){return profile;}
    public String profileHash(){return profileHash;}
    public String assetHash(){return template.assetHashes().get("form.pdf");}
    public String contextHash(){return contextHash;}
    public String system(){return system;}
    public String user(){return user;}
    public GuideCacheRepository.Identity identity(){return new GuideCacheRepository.Identity(contextHash,config.ai().modelId(),config.ai().promptVersion(),
        template.fields().stream().map(f->f.instruction().id()).toList());}
}
