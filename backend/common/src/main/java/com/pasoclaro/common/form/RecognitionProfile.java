package com.pasoclaro.common.form;
import java.util.List;
/** Geometry from the reviewed PDF, never learned from user uploads. */
public record RecognitionProfile(String profileVersion,String templateId,String templateVersion,
        String sourcePdfSha256,double minWordConfidence,double lineTolerance,
        List<Anchor> anchors,List<Field> fields) {
    public RecognitionProfile{anchors=List.copyOf(anchors);fields=List.copyOf(fields);}
    public record Box(double left,double top,double width,double height){}
    public record Anchor(String text,Box bounds){}
    public record Field(String fieldId,String label,String instructionId,String instructionText,
            Box labelBounds,Box instructionBounds,Box responseBounds){}
}
