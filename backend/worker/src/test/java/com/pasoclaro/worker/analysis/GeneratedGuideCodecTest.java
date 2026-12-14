package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.form.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
class GeneratedGuideCodecTest {
    @Test void rejectsMalformedDuplicatePropertyAndTrailingContentBeforeValidation() throws Exception {
        var json=JsonMapper.builder().build();
        var fields=json.readValue(Files.readAllBytes(Path.of("../../templates/taller-demo/v1/schema.json")),FormTemplateVersion.class).fields();
        String example=Files.readString(Path.of("../../contracts/bedrock-guide.example.json"));
        var codec=new GeneratedGuideCodec();
        assertThat(codec.decode(example,"end_turn",fields).items()).hasSize(6);
        String fence=String.valueOf((char)96).repeat(3);
        for(String body:new String[]{"{",example+" {}",example+" trailing",example.replace("\"templateId\":","\"templateId\":\"other\",\"templateId\":"),fence+"json"+example+fence}){
            assertThatThrownBy(()->codec.decode(body,"end_turn",fields)).isInstanceOf(GeneratedGuideValidator.Invalid.class);
        }
    }
    @Test void rejectsControlledAi01ThroughAi07CasesAlsoCheckedAgainstDraft202012() throws Exception {
        var json=JsonMapper.builder().build();
        var fields=json.readValue(Files.readAllBytes(Path.of("../../templates/taller-demo/v1/schema.json")),FormTemplateVersion.class).fields();
        var cases=json.readTree(Files.readAllBytes(Path.of("../../tests/fixtures/model/guide-faults.json"))).get("cases");
        var codec=new GeneratedGuideCodec();
        for(var test:cases){
            if(!"MODEL_RESPONSE".equals(test.get("kind").asText()))continue;
            assertThatThrownBy(()->codec.decode(test.get("body").asText(),test.get("stopReason").asText(),fields))
                .as(test.get("id").asText()).isInstanceOf(GeneratedGuideValidator.Invalid.class);
        }
    }

}
