package com.pasoclaro.api.pdf;

import com.pasoclaro.api.application.TemplateRepository;
import com.pasoclaro.api.web.ApiException;
import com.pasoclaro.common.session.Answer;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.interactive.annotation.*;
import org.springframework.stereotype.Service;

@Service
public class PdfService {
    private final TemplateRepository templates;
    public PdfService(TemplateRepository templates) { this.templates=templates; }
    public byte[] render(Map<String,Answer> answers,long revision) {
        try(var pdf=Loader.loadPDF(templates.bytes("form.pdf"));var output=new ByteArrayOutputStream()) {
            var form=pdf.getDocumentCatalog().getAcroForm();
            var font=form.getDefaultResources().getFont(COSName.getPDFName("NotoSans"));
            for(var definition:templates.template().fields()) {
                var answer=answers.get(definition.id());
                String value=answer==null?"No indicado":answer.displayValue();
                if(answer==null && definition.required()) throw ApiException.of(422,"FORM_INCOMPLETE","Completa las preguntas obligatorias.");
                var field=form.getField(templates.template().pdfFieldMap().get(definition.id()));
                field.setValue(value);
                for(var widget:field.getWidgets()) {
                    var rectangle=widget.getRectangle();
                    var lines=lines(font,value,rectangle.getWidth()-10);
                    if(lines.size()*14>rectangle.getHeight()-4) throw new IllegalStateException("El valor no cabe completo");
                    var appearance=new PDAppearanceStream(pdf);
                    appearance.setBBox(new PDRectangle(rectangle.getWidth(),rectangle.getHeight()));
                    appearance.setResources(form.getDefaultResources());
                    try(var content=new PDPageContentStream(pdf,appearance)) {
                        content.setStrokingColor(.3f,.4f,.35f); content.setLineWidth(.7f);
                        content.addRect(.5f,.5f,rectangle.getWidth()-1,rectangle.getHeight()-1);content.stroke();
                        content.beginText();content.setFont(font,12);content.setLeading(14);
                        content.newLineAtOffset(5,rectangle.getHeight()-15);
                        for(int i=0;i<lines.size();i++) { if(i>0)content.newLine();content.showText(lines.get(i)); }
                        content.endText();
                    }
                    var dictionary=new PDAppearanceDictionary();dictionary.setNormalAppearance(appearance);
                    widget.setAppearance(dictionary);
                }
                field.setReadOnly(true);
            }
            form.setNeedAppearances(false);
            pdf.getDocumentInformation().setCustomMetadataValue("PasoClaroRevision",Long.toString(revision));
            pdf.getDocumentInformation().setCreator("PasoClaro");
            pdf.getDocumentInformation().setCustomMetadataValue("PasoClaroTemplateId",templates.template().templateId());
            pdf.getDocumentInformation().setCustomMetadataValue("PasoClaroTemplateVersion",templates.template().templateVersion());
            pdf.save(output);
            byte[] bytes=output.toByteArray();
            if(bytes.length>2*1024*1024) throw new IllegalStateException("PDF demasiado grande");
            return bytes;
        } catch(ApiException e) { throw e; }
        catch(Exception e) { throw ApiException.unavailable("EXPORT_UNAVAILABLE"); }
    }
    private List<String> lines(PDFont font,String value,float width) throws IOException {
        var lines=new ArrayList<String>();
        var graphemes=Pattern.compile("\\X").matcher(value);
        String line="";
        while(graphemes.find()) {
            String candidate=line+graphemes.group();
            if(font.getStringWidth(candidate)/1000*12>width && !line.isEmpty()) {
                lines.add(line);line=graphemes.group();
            } else line=candidate;
        }
        lines.add(line);
        return lines;
    }
}
