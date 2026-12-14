import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.*;
import tools.jackson.databind.json.JsonMapper;
import com.pasoclaro.common.form.RecognitionProfile;
import com.pasoclaro.common.form.RecognitionProfile.*;

public class GenerateRecognitionProfile {
    record Line(String text,float left,float top,float width,float height,float baseline){}
    static class Positions extends PDFTextStripper {
        final List<Line> lines=new ArrayList<>();
        Positions() throws java.io.IOException {setSortByPosition(true);}
        @Override protected void writeString(String text,List<TextPosition> positions){
            if(positions.isEmpty() || text.isBlank())return;
            float left=positions.stream().map(TextPosition::getXDirAdj).min(Float::compare).orElseThrow();
            float right=positions.stream().map(p->p.getXDirAdj()+p.getWidthDirAdj()).max(Float::compare).orElseThrow();
            float baseline=positions.getFirst().getYDirAdj();
            float height=positions.stream().map(TextPosition::getHeightDir).max(Float::compare).orElseThrow();
            lines.add(new Line(text.strip(),left,baseline-height,right-left,height,baseline));
        }
    }
    static String normalized(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").strip();}
    static Box box(Line l,float w,float h){return new Box(l.left/w,l.top/h,l.width/w,l.height/h);}
    static Box union(List<Line> lines,float w,float h){
        float left=Float.MAX_VALUE,top=Float.MAX_VALUE,right=0,bottom=0;
        for(var l:lines){left=Math.min(left,l.left);top=Math.min(top,l.top);right=Math.max(right,l.left+l.width);bottom=Math.max(bottom,l.top+l.height);}
        return new Box(left/w,top/h,(right-left)/w,(bottom-top)/h);
    }
    public static void main(String[] args) throws Exception {
        Path base=Path.of("templates/taller-demo/v1");var json=JsonMapper.builder().build();
        var schema=json.readTree(Files.readAllBytes(base.resolve("schema.json")));
        byte[] bytes=Files.readAllBytes(base.resolve("form.pdf"));
        try(var pdf=Loader.loadPDF(bytes)){
            if(pdf.getNumberOfPages()!=1)throw new IllegalStateException("Expected one page");
            float w=pdf.getPage(0).getMediaBox().getWidth(),h=pdf.getPage(0).getMediaBox().getHeight();
            var stripper=new Positions();stripper.getText(pdf);
            var anchors=new ArrayList<Anchor>();
            for(String text:List.of("PasoClaro · Inscripción de prueba","Talleres municipales de Villa Ejemplo","Formulario: taller-demo / v1")){
                var line=stripper.lines.stream().filter(l->normalized(l.text).equals(normalized(text))).findFirst().orElseThrow();
                anchors.add(new Anchor(line.text,box(line,w,h)));
            }
            var fields=new ArrayList<Field>();var spacings=new ArrayList<Double>();
            for(var f:schema.path("fields")){
                String id=f.path("id").asText(),label=f.path("label").asText();
                var labelLine=stripper.lines.stream().filter(l->normalized(l.text).equals(normalized(label))).findFirst().orElseThrow();
                var rect=pdf.getDocumentCatalog().getAcroForm().getField(id).getWidgets().getFirst().getRectangle();
                float responseTop=h-rect.getUpperRightY();
                var instruction=stripper.lines.stream().filter(l->l.baseline>labelLine.baseline+1 && l.baseline<responseTop-1).toList();
                String actual=String.join(" ",instruction.stream().map(Line::text).toList());
                if(!normalized(actual).equals(normalized(f.path("instruction").path("text").asText())))
                    throw new IllegalStateException("Instruction geometry does not match "+id);
                for(int i=1;i<instruction.size();i++)spacings.add((double)(instruction.get(i).baseline-instruction.get(i-1).baseline));
                fields.add(new Field(id,label,f.path("instruction").path("id").asText(),
                    f.path("instruction").path("text").asText(),box(labelLine,w,h),union(instruction,w,h),
                    new Box(rect.getLowerLeftX()/w,responseTop/h,rect.getWidth()/w,rect.getHeight()/h)));
            }
            double tolerance=spacings.stream().filter(x->x>0).min(Double::compare).orElseThrow()/h;
            var profile=new RecognitionProfile("r1","taller-demo","v1",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),85,tolerance,anchors,fields);
            Files.writeString(base.resolve("recognition-profile.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(profile)+"\n",StandardCharsets.UTF_8);
            System.out.println("PASS: trusted profile, 3 anchors,6 complete instructions and response exclusion regions");
        }
    }
}
