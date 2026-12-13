import java.nio.file.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import javax.imageio.ImageIO;
public class RenderPdf {
    public static void main(String[] args) throws Exception {
        try(var pdf=Loader.loadPDF(Path.of(args[0]).toFile())) {
            ImageIO.write(new PDFRenderer(pdf).renderImageWithDPI(0,120),"PNG",Path.of(args[1]).toFile());
        }
    }
}
