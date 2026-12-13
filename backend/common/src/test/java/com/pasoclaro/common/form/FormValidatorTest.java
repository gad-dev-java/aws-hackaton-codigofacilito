package com.pasoclaro.common.form;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class FormValidatorTest {
    private final JsonMapper json = JsonMapper.builder().build();
    @SuppressWarnings("unchecked")
    @Test void sharedFixturesAndPrecedence() throws Exception {
        var base = Path.of("../../").toAbsolutePath().normalize();
        var template = json.readValue(base.resolve("templates/taller-demo/v1/schema.json").toFile(), FormTemplateVersion.class);
        Map<String,Object> rules = json.readValue(base.resolve("specs/001-formulario-guiado/contracts/text-rules.json").toFile(), Map.class);
        var normalization = (Map<String,Object>)rules.get("normalization");
        var fields = new HashMap<String,TextRepertoire.FieldRule>();
        ((Map<String,Map<String,Object>>)rules.get("fields")).forEach((id, rule) -> fields.put(id,
                new TextRepertoire.FieldRule(((Number)rule.get("minGraphemes")).intValue(),
                    ((Number)rule.get("maxGraphemes")).intValue(),
                    ((List<String>)rule.get("additionalCharacters")).stream().flatMapToInt(String::codePoints).boxed().collect(Collectors.toSet()),
                    Boolean.TRUE.equals(rule.get("requireAtLeastOneLatinLetter")))));
        var repertoire = new TextRepertoire(ranges(rules.get("latinLetterRanges")), ranges(rules.get("combiningMarkRanges")),
                ((List<String>)normalization.get("spaceCodePoints")).stream().map(this::point).collect(Collectors.toSet()),
                ((Number)rules.get("maxMarksPerGraphemeNfd")).intValue(), fields);
        var validator = new TemplateFormValidator(repertoire);
        var fixtures = json.readValue(base.resolve("specs/001-formulario-guiado/contracts/validation-cases.json").toFile(), Map.class);
        for (var item : (List<Map<String,Object>>)fixtures.get("cases")) {
            var expected = (Map<String,Object>)item.get("expected");
            var result = validator.validate(template, (String)item.get("fieldId"), (String)item.get("rawValue"));
            assertThat(result.valid()).as((String)item.get("id")).isEqualTo(expected.get("valid"));
            if (result.valid()) assertThat(result.value()).as((String)item.get("id")).isEqualTo(expected.get("value"));
            else {
                String category = switch(result.code()) {
                    case "INVALID_CHARACTERS" -> "CHARACTERS";
                    case "TOO_SHORT", "TOO_LONG" -> "LENGTH";
                    case "INVALID_OPTION" -> "CHOICE";
                    default -> result.code();
                };
                assertThat(category).as((String)item.get("id")).isEqualTo(expected.get("error"));
            }
        }
        assertThat(validator.validate(template,"nombreCompleto","A".repeat(80)).valid()).isTrue();
        assertThat(validator.validate(template,"domicilio","A".repeat(140)).valid()).isTrue();
        assertThat(validator.validate(template,"nombreCompleto","A".repeat(81)).code()).isEqualTo("TOO_LONG");
        assertThat(validator.validate(template,"nombreCompleto"," \n ").code()).isEqualTo("INVALID_CHARACTERS");
    }
    private int point(String text) { return Integer.parseInt(text.substring(2),16); }
    @SuppressWarnings("unchecked") private List<TextRepertoire.Range> ranges(Object value) {
        return ((List<List<String>>)value).stream().map(r -> new TextRepertoire.Range(point(r.get(0)),point(r.get(1)))).toList();
    }
}
