package com.pasoclaro.worker.application;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.RecognitionProfile.Box;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.*;
/** Controlled OCR geometry extracted from the reviewed PDF. This is not a Textract result. */
public final class ControlledOcrFixtures {
    private ControlledOcrFixtures(){}
    public static OcrDocument fromReviewedPdf(byte[] bytes) throws Exception{
        var blocks=new ArrayList<OcrDocument.Block>();
        try(var pdf=Loader.loadPDF(bytes)){
            float width=pdf.getPage(0).getMediaBox().getWidth(),height=pdf.getPage(0).getMediaBox().getHeight();
            new PDFTextStripper(){
                int lineId;
                {setSortByPosition(true);}
                @Override protected void writeString(String text,List<TextPosition> positions){
                    if(positions.isEmpty() || text.isBlank())return;
                    String id="line-"+lineId++;var children=new ArrayList<String>();var word=new ArrayList<TextPosition>();
                    for(var glyph:positions){
                        if(glyph.getUnicode().isBlank()){add(word,id,children);word.clear();}
                        else word.add(glyph);
                    }
                    add(word,id,children);
                    blocks.add(new OcrDocument.Block(id,"LINE",text.strip(),99d,1,bounds(positions),polygon(bounds(positions)),children,null));
                }
                void add(List<TextPosition> glyphs,String line,List<String> children){
                    if(glyphs.isEmpty())return;
                    String id=line+"-word-"+children.size();children.add(id);
                    String text=String.join("",glyphs.stream().map(TextPosition::getUnicode).toList());
                    Box box=bounds(glyphs);blocks.add(new OcrDocument.Block(id,"WORD",text,99d,1,box,polygon(box),List.of(),null));
                }
                Box bounds(List<TextPosition> positions){
                    double left=positions.stream().mapToDouble(TextPosition::getXDirAdj).min().orElseThrow();
                    double right=positions.stream().mapToDouble(p->p.getXDirAdj()+p.getWidthDirAdj()).max().orElseThrow();
                    double top=positions.stream().mapToDouble(p->p.getYDirAdj()-p.getHeightDir()).min().orElseThrow();
                    double bottom=positions.stream().mapToDouble(TextPosition::getYDirAdj).max().orElseThrow();
                    return new Box(left/width,top/height,(right-left)/width,(bottom-top)/height);
                }
            }.getText(pdf);
        }
        return new OcrDocument(1,"CONTROLLED_PDF_GEOMETRY_NOT_TEXTRACT",blocks);
    }
    static List<RecognizedSource.Point> polygon(Box b){return List.of(new RecognizedSource.Point(b.left(),b.top()),new RecognizedSource.Point(b.left()+b.width(),b.top()),
        new RecognizedSource.Point(b.left()+b.width(),b.top()+b.height()),new RecognizedSource.Point(b.left(),b.top()+b.height()));}
}
