package com.pasoclaro.common.form;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
public final class GeneratedGuideValidator {
    public static final class Invalid extends RuntimeException{
        public Invalid(){super("La explicación no cumple el contrato revisado");}
    }
    private static final Pattern EXTERNAL=Pattern.compile("\\b(dni|documento de identidad|identificacion|pago|pagar|pague|paguen|abonar|certificado|firma|firmar|diagnostico|pasaporte|tarjeta de credito)\\b");
    private static final Pattern OPTIONAL=Pattern.compile("\\b(opcional|sin responder|en blanco|no responder|puedes omitir|puede omitir|no es necesario responder|no tienes que responder)\\b");
    private static final Pattern FOREIGN_OPTION=Pattern.compile("\\b(noche|nocturno|nocturna|oeste|domingo|sabado|lunes|martes|miercoles|jueves|viernes|cocina|carpinteria|musica)\\b");
    private String normalized(String text){return Normalizer.normalize(text,Normalizer.Form.NFKD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
    private String string(Object value){if(!(value instanceof String s))throw new Invalid();return s;}
    private Map<?,?> object(Object value,Set<String> keys){
        if(!(value instanceof Map<?,?> map) || !map.keySet().equals(keys))throw new Invalid();return map;
    }
    private Set<String> intervals(String text){
        var matcher=Pattern.compile("(?<![0-9])([0-9]{1,2})(?::([0-9]{2}))?\\s*(?:a|hasta|[-–])\\s*([0-9]{1,2})(?::([0-9]{2}))?").matcher(text);
        var result=new HashSet<String>();
        while(matcher.find())result.add(Integer.parseInt(matcher.group(1))+":"+(matcher.group(2)==null?0:Integer.parseInt(matcher.group(2)))
            +"-"+Integer.parseInt(matcher.group(3))+":"+(matcher.group(4)==null?0:Integer.parseInt(matcher.group(4))));
        return result;
    }
    public GeneratedGuide validate(Object decoded,List<FormField> fields,String stopReason){
        if(!"end_turn".equals(stopReason) || fields.size()!=6)throw new Invalid();
        var root=object(decoded,Set.of("templateId","templateVersion","language","items"));
        if(!"taller-demo".equals(root.get("templateId")) || !"v1".equals(root.get("templateVersion")) || !"es".equals(root.get("language")))throw new Invalid();
        if(!(root.get("items") instanceof List<?> items) || items.size()!=6)throw new Invalid();
        var result=new ArrayList<GeneratedGuide.Item>();
        for(int i=0;i<6;i++){
            var field=fields.get(i);var item=object(items.get(i),Set.of("fieldId","instructionId","explanation"));
            if(!field.id().equals(item.get("fieldId")) || !field.instruction().id().equals(item.get("instructionId")))throw new Invalid();
            String text=string(item.get("explanation"));
            int length=text.codePointCount(0,text.length());
            if(text.isBlank() || length>280 || text.strip().split("\\s+").length>50 || !text.equals(text.strip())
                    || text.codePoints().anyMatch(Character::isISOControl) || text.contains("<") || text.contains(">") || text.indexOf(96)>=0
                    || text.contains("**") || text.contains("__") || text.matches("(?s).*\\[[^]]*\\]\\(.*")
                    || text.matches("(?s).*(https?://|www\\.).*") || text.startsWith("#"))throw new Invalid();
            String simple=normalized(text);
            if(EXTERNAL.matcher(simple).find())throw new Invalid();
            if(field.required() && OPTIONAL.matcher(simple).find())throw new Invalid();
            if(!field.required() && (!OPTIONAL.matcher(simple).find()
                    || simple.replace("no tienes que responder","").matches("(?s).*\\b(debes|tienes que|obligatorio|obligatoria|obligatoriamente)\\b.*")))throw new Invalid();
            String canonical=normalized(field.instruction().text()+" "+String.join(" ",field.options().stream().map(FormField.Choice::label).toList()));
            var allowedNumbers=new HashSet<>(KnownFormRecognizer.tokens(canonical).stream().filter(t->t.matches("[0-9]+")).toList());
            if(KnownFormRecognizer.tokens(text).stream().filter(t->t.matches("[0-9]+")).anyMatch(t->!allowedNumbers.contains(t)))throw new Invalid();
            if(!intervals(canonical).containsAll(intervals(simple)))throw new Invalid();
            // Bounded option checks complement schema rules; they are not a universal semantic judge.
            var foreign=FOREIGN_OPTION.matcher(simple);
            while(foreign.find())if(!canonical.contains(foreign.group()))throw new Invalid();
            result.add(new GeneratedGuide.Item(field.id(),field.instruction().id(),text));
        }
        return new GeneratedGuide("taller-demo","v1","es",result);
    }
}
