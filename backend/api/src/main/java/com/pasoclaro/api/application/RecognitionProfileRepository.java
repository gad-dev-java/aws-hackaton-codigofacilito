package com.pasoclaro.api.application;
import com.pasoclaro.api.storage.ObjectHashes;
import com.pasoclaro.common.form.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
@Component
public class RecognitionProfileRepository {
    private final RecognitionProfile profile;
    private final String hash;
    public RecognitionProfileRepository(TemplateRepository templates,JsonMapper json){
        byte[] bytes=templates.bytes("recognition-profile.json");
        profile=json.readValue(bytes,RecognitionProfile.class);hash=ObjectHashes.sha256(bytes);
        if(!templates.pdfAssetHash().equals(profile.sourcePdfSha256()) || profile.fields().size()!=6
                || !profile.fields().stream().map(RecognitionProfile.Field::fieldId).toList().equals(FormField.IDS))
            throw new IllegalStateException("Perfil OCR incompatible");
        for(var field:profile.fields()){
            var canonical=templates.template().field(field.fieldId());
            if(!canonical.label().equals(field.label()) || !canonical.instruction().id().equals(field.instructionId())
                    || !canonical.instruction().text().equals(field.instructionText()))throw new IllegalStateException("Fuente OCR incompatible");
        }
    }
    public RecognitionProfile profile(){return profile;}
    public String hash(){return hash;}
}
