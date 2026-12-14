package com.pasoclaro.common.form;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
class GeneratedGuideValidatorTest {
    JsonMapper json=JsonMapper.builder().build();
    List<FormField> fields(){
        try(var input=getClass().getResourceAsStream("/templates/taller-demo/v1/schema.json")){
            return json.readValue(input,FormTemplateVersion.class).fields();
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
    @SuppressWarnings("unchecked") Map<String,Object> example() throws Exception{
        return json.readValue(Files.readAllBytes(Path.of("../../contracts/bedrock-guide.example.json")),Map.class);
    }
    @SuppressWarnings("unchecked") Map<String,Object> item(Map<String,Object> root,int index){return (Map<String,Object>)((List<?>)root.get("items")).get(index);}
    void invalid(Object root){assertThatThrownBy(()->new GeneratedGuideValidator().validate(root,fields(),"end_turn")).isInstanceOf(GeneratedGuideValidator.Invalid.class);}
    @Test void acceptsContractExampleAndKeepsGenericContent() throws Exception{
        var guide=new GeneratedGuideValidator().validate(example(),fields(),"end_turn");
        assertThat(guide.items()).hasSize(6);
        assertThat(guide.items().getLast().explanation()).contains("sin responder");
        assertThat(guide.toString()).doesNotContain("Escribe");
    }
    @Test void rejectsDuplicateMissingWrongReferenceUnknownPropertyOrOrder() throws Exception{
        var a=example();item(a,1).put("fieldId","nombreCompleto");invalid(a);
        var b=example();((List<?>)b.get("items")).removeLast();invalid(b);
        var c=example();item(c,0).put("instructionId","another");invalid(c);
        var d=example();d.put("sessionId","forbidden");invalid(d);
        var e=example();Collections.swap((List<?>)e.get("items"),0,1);invalid(e);
    }
    @Test void rejectsInventedRequirementsLostOptionalityOptionsHoursAndUnsafeOutput() throws Exception{
        for(String text:List.of("Adjunta tu DNI.","Primero debes pagar.","Añade un certificado.","Firma la solicitud.",
                "Indica tu diagnóstico.","<b>Escribe un nombre</b>","**Escribe** un nombre","Puedes dejar sin responder.")){
            var a=example();item(a,0).put("explanation",text);invalid(a);
        }
        for(var test:List.of(Map.entry(5,"Elige obligatoriamente un apoyo."),Map.entry(2,"Elige Oeste."),
                Map.entry(4,"Elige de 10 a 12."),Map.entry(4,"Elige de 9 a 15."),Map.entry(5,"Es opcional, pero debes elegir."),Map.entry(4,"Elige el turno de noche."))){
            var a=example();item(a,test.getKey()).put("explanation",test.getValue());invalid(a);
        }
        var longText=example();item(longText,0).put("explanation","x".repeat(281));invalid(longText);
    }
    @Test void rejectsEveryNonFinalStopReason() throws Exception{
        for(String stop:List.of("max_tokens","tool_use","content_filtered","stop_sequence")){
            var root=example();assertThatThrownBy(()->new GeneratedGuideValidator().validate(root,fields(),stop)).isInstanceOf(GeneratedGuideValidator.Invalid.class);
        }
    }
}
