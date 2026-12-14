package com.pasoclaro.common.document;
import java.util.List;
public record RecognizedSource(String fieldId,String instructionId,String text,int pageNumber,
        List<Point> geometry,double confidence) {
    public RecognizedSource { geometry=List.copyOf(geometry); }
    public record Point(double x,double y) {}
    @Override public String toString(){return "RecognizedSource[field="+fieldId+",page="+pageNumber+"]";}
}
