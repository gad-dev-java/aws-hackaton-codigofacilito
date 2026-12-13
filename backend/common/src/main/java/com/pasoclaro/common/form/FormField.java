package com.pasoclaro.common.form;

import java.util.List;

public record FormField(
        String id, int order, String label, String question, boolean required,
        String kind, String example, Instruction instruction,
        List<Choice> options, TextValidation textValidation) {
    public static final List<String> IDS = List.of(
            "nombreCompleto", "domicilio", "distrito", "taller", "turno", "apoyoPreferido");
    public FormField { options = List.copyOf(options); }
    public record Instruction(String id, String text, int pageNumber) {}
    public record Choice(String value, String label) {}
    public record TextValidation(
            int minGraphemes, int maxGraphemes, String characterSet, String normalization) {}
}
