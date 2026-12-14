import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.interactive.form.*;
import org.apache.pdfbox.cos.COSName;
import tools.jackson.databind.json.JsonMapper;

/** Explicit preparation tool. Never executed by the application or a normal build. */
public class GenerateDemoPdf {
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        Path base = Path.of("templates/taller-demo/v1");
        Map<String,Object> schema = JsonMapper.builder().build().readValue(base.resolve("schema.json").toFile(), Map.class);
        generate(base,schema,base.resolve("form.pdf"));
    }
    @SuppressWarnings("unchecked")
    public static void generate(Path base,Map<String,Object> schema,Path destination) throws Exception {
        try (var pdf = new PDDocument()) {
            var page = new PDPage(PDRectangle.A4); pdf.addPage(page);
            var font = PDType0Font.load(pdf, base.resolve("fonts/NotoSans-Regular.ttf").toFile());
            // AcroForm appearances require the complete font, rather than a text subset.
            try (var input = Files.newInputStream(base.resolve("fonts/NotoSans-Regular.ttf"))) {
                font = PDType0Font.load(pdf,input,false);
            }
            var form = new PDAcroForm(pdf); pdf.getDocumentCatalog().setAcroForm(form);
            var resources = new PDResources(); resources.put(COSName.getPDFName("NotoSans"),font);
            form.setDefaultResources(resources); form.setDefaultAppearance("/NotoSans 12 Tf 0 g");
            form.setNeedAppearances(false);
            try (var content = new PDPageContentStream(pdf,page)) {
                text(content,font,18,45,800,"PasoClaro · Inscripción de prueba");
                text(content,font,12,45,778,"Talleres municipales de Villa Ejemplo");
                wrap(content,font,9,45,758,500,(String)schema.get("demoNotice"));
                var fields = (List<Map<String,Object>>)schema.get("fields");
                float top = 710;
                int[] rows = {100,120,80,80,90,110};
                for (int i=0; i<fields.size(); i++) {
                    var definition = fields.get(i);
                    String id = (String)definition.get("id");
                    text(content,font,11,45,top,(String)definition.get("label"));
                    var instruction = (Map<String,Object>)definition.get("instruction");
                    wrap(content,font,8,45,top-14,500,(String)instruction.get("text"));
                    var field = new PDTextField(form);
                    field.setPartialName(id); field.setMultiline(true);
                    field.setDefaultAppearance("/NotoSans 12 Tf 0 g");
                    var widget = field.getWidgets().getFirst();
                    // The widest admitted Latin letters need three/five lines at 12 pt.
                    float height = switch(id) {case "nombreCompleto" -> 62; case "domicilio" -> 82; default -> 30;};
                    widget.setRectangle(new PDRectangle(45,top-rows[i]+10,500,height));
                    widget.setPage(page);
                    var appearance = new org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceCharacteristicsDictionary(new org.apache.pdfbox.cos.COSDictionary());
                    appearance.setBorderColour(new org.apache.pdfbox.pdmodel.graphics.color.PDColor(new float[]{.2f,.3f,.25f},org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE));
                    widget.setAppearanceCharacteristics(appearance);
                    page.getAnnotations().add(widget); form.getFields().add(field);
                    field.setValue("");
                    top -= rows[i];
                }
                text(content,font,9,45,75,"Demostración: no constituye una inscripción ni debe contener datos reales.");
                text(content,font,9,45,56,"Formulario: "+schema.get("templateId")+" / "+schema.get("templateVersion"));
            }
            pdf.getDocumentInformation().setTitle((String)schema.get("title"));
            pdf.getDocumentInformation().setAuthor("PasoClaro");
            pdf.getDocumentInformation().setCustomMetadataValue("PasoClaroTemplateId",(String)schema.get("templateId"));
            pdf.getDocumentInformation().setCustomMetadataValue("PasoClaroTemplateVersion",(String)schema.get("templateVersion"));
            pdf.save(destination.toFile());
        }
    }
    static void text(PDPageContentStream c,PDType0Font font,float size,float x,float y,String value) throws Exception {
        c.beginText(); c.setFont(font,size); c.newLineAtOffset(x,y); c.showText(value); c.endText();
    }
    static void wrap(PDPageContentStream c,PDType0Font font,float size,float x,float y,float width,String value) throws Exception {
        String line="";
        for(String word:value.split(" ")) {
            String candidate=line.isEmpty()?word:line+" "+word;
            if(font.getStringWidth(candidate)/1000*size>width && !line.isEmpty()) {
                text(c,font,size,x,y,line); y-=size+3; line=word;
            } else line=candidate;
        }
        if(!line.isEmpty()) text(c,font,size,x,y,line);
    }
}
