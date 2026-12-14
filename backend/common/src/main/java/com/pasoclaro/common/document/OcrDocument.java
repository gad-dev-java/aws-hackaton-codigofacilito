package com.pasoclaro.common.document;
import com.pasoclaro.common.form.RecognitionProfile.Box;
import java.util.List;
/** Private OCR result. No session answers are inferred from these blocks. */
public record OcrDocument(int pageCount,String modelVersion,List<Block> blocks){
    public OcrDocument{blocks=List.copyOf(blocks);}
    @Override public String toString(){return "OcrDocument[pages="+pageCount+",blocks="+blocks.size()+"]";}
    public record Block(String id,String type,String text,Double confidence,int page,Box bounds,
            List<RecognizedSource.Point> polygon,List<String> childIds,Double rotationAngle){
        public Block{polygon=List.copyOf(polygon);childIds=List.copyOf(childIds);}
        @Override public String toString(){return "OcrBlock[type="+type+",page="+page+"]";}
    }
}
