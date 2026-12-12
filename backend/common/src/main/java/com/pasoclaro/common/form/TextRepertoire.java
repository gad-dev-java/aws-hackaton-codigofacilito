package com.pasoclaro.common.form;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record TextRepertoire(
        List<Range> latinLetters, List<Range> combiningMarks, Set<Integer> spaces,
        int maxMarksPerGraphemeNfd, Map<String, FieldRule> fields) {
    public TextRepertoire {
        latinLetters = List.copyOf(latinLetters);
        combiningMarks = List.copyOf(combiningMarks);
        spaces = Set.copyOf(spaces);
        fields = Map.copyOf(fields);
    }
    public boolean isLetter(int point) { return latinLetters.stream().anyMatch(r -> r.contains(point)); }
    public boolean isMark(int point) { return combiningMarks.stream().anyMatch(r -> r.contains(point)); }
    public record Range(int first, int last) {
        public boolean contains(int point) { return point >= first && point <= last; }
    }
    public record FieldRule(
            int minGraphemes, int maxGraphemes, Set<Integer> additionalCharacters,
            boolean requireAtLeastOneLatinLetter) {
        public FieldRule { additionalCharacters = Set.copyOf(additionalCharacters); }
    }
}
