package com.pasoclaro.api.pdf;

import com.pasoclaro.api.application.TemplateRepository;
import com.pasoclaro.common.session.Answer;
import java.time.Instant;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class PdfServiceTest {
    @Test void sixFieldsLabelsOmissionMaximumsAndEmbeddedFont() throws Exception {
        var templates = new TemplateRepository(JsonMapper.builder().build());
        try(var blank=Loader.loadPDF(templates.bytes("form.pdf"))) {
            assertThat(new PDFTextStripper().getText(blank)).contains("taller-demo / v1");
            assertThat(blank.getDocumentInformation().getCustomMetadataValue("PasoClaroTemplateVersion")).isEqualTo("v1");
        }
        var service = new PdfService(templates);
        var values = new LinkedHashMap<String,Answer>();
        Map<String,String> input = Map.of("nombreCompleto","Á".repeat(80),"domicilio","Ü".repeat(140),
                "distrito","centro","taller","alfabetizacion-digital","turno","manana");
        input.forEach((id,value) -> {
            var field = templates.template().field(id);
            String display = field.options().isEmpty() ? value : field.options().stream()
                    .filter(o -> o.value().equals(value)).findFirst().orElseThrow().label();
            values.put(id,new Answer(id,value,display,true,1,Instant.EPOCH));
        });
        byte[] result = service.render(values,5);
        var evidence=java.nio.file.Path.of("../../.local/verification/pdf-maximos.pdf");
        java.nio.file.Files.createDirectories(evidence.getParent());
        java.nio.file.Files.write(evidence,result);
        assertThat(result.length).isLessThanOrEqualTo(2*1024*1024);
        try (var pdf = Loader.loadPDF(result)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            var form = pdf.getDocumentCatalog().getAcroForm();
            assertThat(form.getFields()).hasSize(6);
            values.forEach((id,answer) -> assertThat(form.getField(id).getValueAsString()).isEqualTo(answer.displayValue()));
            assertThat(form.getField("apoyoPreferido").getValueAsString()).isEqualTo("No indicado");
            assertThat(form.getNeedAppearances()).isFalse();
            assertThat(pdf.getDocumentInformation().getCustomMetadataValue("PasoClaroTemplateId")).isEqualTo("taller-demo");
            assertThat(pdf.getDocumentInformation().getCustomMetadataValue("PasoClaroTemplateVersion")).isEqualTo("v1");
            assertThat(pdf.getDocumentInformation().getCustomMetadataValue("PasoClaroRevision")).isEqualTo("5");
            var font = form.getDefaultResources().getFont(org.apache.pdfbox.cos.COSName.getPDFName("NotoSans"));
            assertThat(font.isEmbedded()).isTrue();
            form.flatten();
            assertThat(new PDFTextStripper().getText(pdf)).contains("Demostración","No indicado","Alfabetización digital","taller-demo / v1");
        }
        values.put("nombreCompleto",new Answer("nombreCompleto","W".repeat(80),"W".repeat(80),true,1,Instant.EPOCH));
        values.put("domicilio",new Answer("domicilio","W".repeat(140),"W".repeat(140),true,1,Instant.EPOCH));
        assertThat(service.render(values,5).length).isLessThanOrEqualTo(2097152);
    }
}
