package com.pasoclaro.common.form;

import java.util.List;
import java.util.Map;

public record FormTemplateVersion(
        String templateId, String templateVersion, String title, String demoNotice,
        String language, int pageCount, List<FormField> fields,
        Map<String, String> pdfFieldMap, Map<String, String> assetHashes) {
    public FormTemplateVersion {
        fields = List.copyOf(fields);
        pdfFieldMap = Map.copyOf(pdfFieldMap);
        assetHashes = Map.copyOf(assetHashes);
    }
    public FormField field(String id) {
        return fields.stream().filter(field -> field.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Campo desconocido"));
    }
}
