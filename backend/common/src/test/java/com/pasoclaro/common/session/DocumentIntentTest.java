package com.pasoclaro.common.session;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
class DocumentIntentTest {
    final JsonMapper json=JsonMapper.builder().build();
    @Test void legacyExportAndDocumentPayloadStaySeparateAndRedacted(){
        UUID key=UUID.randomUUID(),doc=UUID.randomUUID();
        var legacy=new IdempotentIntent(key,"hash","COMPLETED",null,0,200,"secret",true,1000);
        assertThat(json.readTree(json.writeValueAsString(legacy)).has("documentOperation")).isFalse();
        var document=new IdempotentIntent(key,"hash","IN_PROGRESS","owner",35,0,null,false,1000,
                new IdempotentIntent.DocumentOperation(doc,true,"copy"));
        var decoded=json.readValue(json.writeValueAsString(document),IdempotentIntent.class);
        assertThat(decoded.documentOperation().documentId()).isEqualTo(doc);
        assertThat(decoded.generationReserved()).isFalse();
        assertThat(decoded.documentOperation().analysisReserved()).isTrue();
        assertThat(legacy.toString()).doesNotContain("secret","hash");
    }
}
