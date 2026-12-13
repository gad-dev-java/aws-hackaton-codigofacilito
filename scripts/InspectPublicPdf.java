import org.apache.pdfbox.Loader;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import tools.jackson.databind.json.JsonMapper;
public class InspectPublicPdf {
    public static void main(String[] args) throws Exception {
        try(var pdf=Loader.loadPDF(Path.of(args[0]).toFile())){
            var values=new LinkedHashMap<String,String>();
            pdf.getDocumentCatalog().getAcroForm().getFields().forEach(field->values.put(field.getFullyQualifiedName(),field.getValueAsString()));
            var output=new LinkedHashMap<String,Object>();
            output.put("pages",pdf.getNumberOfPages());output.put("fields",values);
            JsonMapper.builder().build().writeValue(Path.of(args[1]).toFile(),output);
            if(args.length>2)javax.imageio.ImageIO.write(new org.apache.pdfbox.rendering.PDFRenderer(pdf).renderImageWithDPI(0,110),"png",Path.of(args[2]).toFile());
        }
    }
}
