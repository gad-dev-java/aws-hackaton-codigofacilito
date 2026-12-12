package com.pasoclaro.common.form;

import java.text.Normalizer;
import java.util.regex.Pattern;

public final class TemplateFormValidator implements FormValidator {
    private static final Pattern GRAPHEME = Pattern.compile("\\X");
    private final TextRepertoire repertoire;
    public TemplateFormValidator(TextRepertoire repertoire) { this.repertoire = repertoire; }
    @Override public Result validate(FormTemplateVersion template, String id, String raw) {
        var field = template.fields().stream().filter(f -> f.id().equals(id)).findFirst().orElse(null);
        if (field == null) return Result.rejected("UNKNOWN_FIELD","Esta pregunta no pertenece al formulario.");
        if (!"TEXT".equals(field.kind())) {
            if (raw == null || (field.required() && raw.isBlank())) {
                if (!field.required()) return Result.accepted(null,"No indicado");
                return Result.rejected("REQUIRED", required(id));
            }
            return field.options().stream().filter(o -> o.value().equals(raw)).findFirst()
                    .map(o -> Result.accepted(o.value(),o.label()))
                    .orElseGet(() -> Result.rejected("INVALID_OPTION", choice(id)));
        }
        if (raw == null) return Result.rejected("REQUIRED",required(id));
        if (raw.codePoints().anyMatch(this::rawForbidden)) return Result.rejected("INVALID_CHARACTERS",characters(id));
        String value = normalize(raw);
        if (value.isEmpty()) return Result.rejected("REQUIRED",required(id));
        var rule = repertoire.fields().get(id);
        boolean letter = false;
        var graphemes = GRAPHEME.matcher(value);
        int length = 0;
        while(graphemes.find()) {
            length++;
            String nfd = Normalizer.normalize(graphemes.group(),Normalizer.Form.NFD);
            boolean baseLetter = false;
            int marks = 0;
            for(int point : nfd.codePoints().toArray()) {
                if(repertoire.isLetter(point)) { baseLetter=true; letter=true; }
                else if(repertoire.isMark(point)) {
                    if(!baseLetter || ++marks>repertoire.maxMarksPerGraphemeNfd())
                        return Result.rejected("INVALID_CHARACTERS",characters(id));
                } else if(!rule.additionalCharacters().contains(point))
                    return Result.rejected("INVALID_CHARACTERS",characters(id));
            }
            // Also check the normalized repertoire, including composed characters and ligatures.
            for(int point:graphemes.group().codePoints().toArray())
                if(!repertoire.isLetter(point) && !repertoire.isMark(point) && !rule.additionalCharacters().contains(point))
                    return Result.rejected("INVALID_CHARACTERS",characters(id));
        }
        if(rule.requireAtLeastOneLatinLetter() && !letter) return Result.rejected("INVALID_CHARACTERS",characters(id));
        if(length<rule.minGraphemes() || length>rule.maxGraphemes())
            return Result.rejected(length<rule.minGraphemes()?"TOO_SHORT":"TOO_LONG",length(id));
        return Result.accepted(value,value);
    }
    private boolean rawForbidden(int point) {
        int type=Character.getType(point);
        return type==Character.CONTROL || type==Character.FORMAT
                || type==Character.LINE_SEPARATOR || type==Character.PARAGRAPH_SEPARATOR;
    }
    public String normalize(String raw) {
        var out = new StringBuilder();
        Normalizer.normalize(raw,Normalizer.Form.NFC).codePoints().forEach(p -> out.appendCodePoint(repertoire.spaces().contains(p)?32:p));
        return out.toString().replaceAll(" +"," ").replaceAll("^ | $","");
    }
    private String required(String id) { return switch(id) {
        case "nombreCompleto" -> "Escribe un nombre inventado.";
        case "domicilio" -> "Escribe una dirección inventada.";
        case "distrito" -> "Elige un distrito de prueba.";
        default -> choice(id);
    }; }
    private String choice(String id) { return switch(id) {
        case "distrito" -> "Elige Norte, Centro o Sur.";
        case "taller" -> "Elige uno de los tres talleres de la lista.";
        case "turno" -> "Elige Mañana o Tarde.";
        default -> "Elige un apoyo de la lista o usa «Omitir y continuar».";
    }; }
    private String characters(String id) {
        return id.equals("nombreCompleto")
                ? "Usa letras latinas con sus acentos, espacios, puntos, guiones o apóstrofos; incluye al menos una letra."
                : "Escribe la dirección en una sola línea con letras latinas y sus acentos, números, espacios y signos de puntuación.";
    }
    private String length(String id) {
        return id.equals("nombreCompleto")?"Usa entre 2 y 80 caracteres para el nombre.":"Usa entre 5 y 140 caracteres para la dirección.";
    }
}
