package com.pasoclaro.api.application;

import com.pasoclaro.api.storage.ObjectHashes;
import com.pasoclaro.common.form.*;
import java.io.*;
import java.util.*;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TemplateRepository {
    private static final String ROOT="/templates/taller-demo/v1/";
    private final FormTemplateVersion template;
    private final PreparedGuide guide;
    private final TemplateFormValidator validator;
    private final String assetPrefix;
    @SuppressWarnings("unchecked")
    public TemplateRepository(JsonMapper json) {
        try(var format=getClass().getResourceAsStream("/template-assets-format.txt")) {
            if(format==null || !new String(format.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).strip().equals("content-addressed-v1"))
                throw new IllegalStateException("Formato de recursos de publicación inválido");
        } catch(IOException e) {throw new IllegalStateException("No se pudo leer el formato de recursos",e);}
        byte[] definition=bytes("schema.json");
        template=json.readValue(definition,FormTemplateVersion.class);
        assetPrefix="templates/taller-demo/v1/bundles/"+ObjectHashes.sha256(definition)+"/";
        if(!"taller-demo".equals(template.templateId()) || !"v1".equals(template.templateVersion())
                || !template.fields().stream().map(FormField::id).toList().equals(FormField.IDS)
                || template.pageCount()!=1 || template.fields().stream().filter(FormField::required).count()!=5)
            throw new IllegalStateException("Definición inválida");
        Set<String> expected=Set.of("form.pdf","guide.json","text-rules.json","fonts/NotoSans-Regular.ttf","fonts/OFL.txt");
        if(!template.assetHashes().keySet().equals(expected)) throw new IllegalStateException("Manifiesto incompleto");
        template.assetHashes().forEach((name,hash) -> {
            if(!hash.equals(ObjectHashes.sha256(bytes(name)))) throw new IllegalStateException("Recurso modificado: "+name);
        });
        guide=json.readValue(bytes("guide.json"),PreparedGuide.class);
        if(!"READY".equals(guide.status()) || !"PREPARED".equals(guide.origin()) || guide.documentId()!=null
                || !template.templateVersion().equals(guide.templateVersion())
                || !guide.items().stream().map(PreparedGuide.Item::fieldId).toList().equals(FormField.IDS))
            throw new IllegalStateException("Guía inválida");
        for(var item:guide.items()) {
            var original=template.field(item.fieldId()).instruction();
            if(!original.id().equals(item.source().instructionId()) || !original.text().equals(item.source().text())
                    || item.source().pageNumber()!=1 || item.source().documentId()!=null)
                throw new IllegalStateException("La guía perdió su fuente");
        }
        Map<String,Object> rules=json.readValue(bytes("text-rules.json"),Map.class);
        if(!template.assetHashes().get("fonts/NotoSans-Regular.ttf").equals(((Map<String,Object>)rules.get("font")).get("sha256")))
            throw new IllegalStateException("Fuente distinta del repertorio");
        var normalization=(Map<String,Object>)rules.get("normalization");
        var fields=new HashMap<String,TextRepertoire.FieldRule>();
        ((Map<String,Map<String,Object>>)rules.get("fields")).forEach((id,rule) -> fields.put(id,
                new TextRepertoire.FieldRule(((Number)rule.get("minGraphemes")).intValue(),
                        ((Number)rule.get("maxGraphemes")).intValue(),
                        ((List<String>)rule.get("additionalCharacters")).stream().flatMapToInt(String::codePoints).boxed().collect(Collectors.toSet()),
                        Boolean.TRUE.equals(rule.get("requireAtLeastOneLatinLetter")))));
        validator=new TemplateFormValidator(new TextRepertoire(ranges(rules.get("latinLetterRanges")),ranges(rules.get("combiningMarkRanges")),
                ((List<String>)normalization.get("spaceCodePoints")).stream().map(this::point).collect(Collectors.toSet()),
                ((Number)rules.get("maxMarksPerGraphemeNfd")).intValue(),fields));
        try(var pdf=Loader.loadPDF(bytes("form.pdf"))) {
            var form=pdf.getDocumentCatalog().getAcroForm();
            if(pdf.getNumberOfPages()!=1 || form==null || form.getFields().size()!=6
                    || !template.pdfFieldMap().keySet().equals(Set.copyOf(FormField.IDS)))
                throw new IllegalStateException("PDF de plantilla inválido");
            template.pdfFieldMap().forEach((id,name) -> {
                if(form.getField(name)==null) throw new IllegalStateException("Falta campo PDF: "+id);
            });
        } catch(IOException e) { throw new IllegalStateException("PDF ilegible",e); }
    }
    public FormTemplateVersion template() { return template; }
    public String assetPrefix() { return assetPrefix; }
    public String pdfAssetHash() { return template.assetHashes().get("form.pdf"); }
    public PreparedGuide guide() { return guide; }
    public TemplateFormValidator validator() { return validator; }
    public byte[] bytes(String name) {
        if(name.contains("..") || name.startsWith("/")) throw new IllegalArgumentException("Recurso inválido");
        try(var input=getClass().getResourceAsStream(ROOT+name)) {
            if(input==null) throw new IllegalStateException("Falta recurso revisado: "+name);
            return input.readAllBytes();
        } catch(IOException e) { throw new IllegalStateException("Recurso ilegible",e); }
    }
    private int point(String value) { return Integer.parseInt(value.substring(2),16); }
    @SuppressWarnings("unchecked") private List<TextRepertoire.Range> ranges(Object object) {
        return ((List<List<String>>)object).stream().map(r -> new TextRepertoire.Range(point(r.get(0)),point(r.get(1)))).toList();
    }
}
