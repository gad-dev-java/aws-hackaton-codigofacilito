package com.pasoclaro.worker.analysis;
import com.pasoclaro.common.document.*;
import com.pasoclaro.common.form.RecognitionProfile.Box;
import java.util.*;
import software.amazon.awssdk.services.textract.model.*;
public final class OcrResultMapper {
    public OcrDocument map(DetectDocumentTextResponse response){
        int pages=response.documentMetadata()==null || response.documentMetadata().pages()==null?1:response.documentMetadata().pages();
        if(pages!=1)throw new DocumentRejectedException("MULTIPLE_PAGES");
        if(response.blocks().isEmpty() || response.blocks().size()>4096)throw new DocumentRejectedException("UNREADABLE_DOCUMENT");
        var ids=new HashSet<String>();var result=new ArrayList<OcrDocument.Block>();
        for(var b:response.blocks()){
            if(!List.of(BlockType.PAGE,BlockType.LINE,BlockType.WORD).contains(b.blockType()))continue;
            if(b.id()==null || !ids.add(b.id()))throw new IllegalStateException("Bloques OCR inválidos");
            var g=b.geometry();
            if(g==null || g.boundingBox()==null)throw new IllegalStateException("Falta geometría OCR");
            var box=g.boundingBox();
            var bounds=new Box(coordinate(box.left()),coordinate(box.top()),coordinate(box.width()),coordinate(box.height()));
            var polygon=g.polygon().stream().map(p->new RecognizedSource.Point(coordinate(p.x()),coordinate(p.y()))).toList();
            var children=b.relationships().stream().filter(r->r.type()==RelationshipType.CHILD).flatMap(r->r.ids().stream()).toList();
            Double confidence=b.confidence()==null?null:(double)b.confidence();
            if(confidence!=null && (!Double.isFinite(confidence) || confidence<0 || confidence>100))throw new IllegalStateException("Confianza OCR inválida");
            int page=b.page()==null?1:b.page();
            if(page!=1)throw new DocumentRejectedException("MULTIPLE_PAGES");
            result.add(new OcrDocument.Block(b.id(),b.blockTypeAsString(),b.text(),confidence,page,bounds,polygon,children,
                g.rotationAngle()==null?null:(double)g.rotationAngle()));
        }
        if(result.stream().noneMatch(b->"PAGE".equals(b.type())) || result.stream().noneMatch(b->"WORD".equals(b.type())))
            throw new DocumentRejectedException("UNREADABLE_DOCUMENT");
        if(result.stream().flatMap(b->b.childIds().stream()).anyMatch(id->!ids.contains(id)))throw new IllegalStateException("Relación OCR inválida");
        return new OcrDocument(1,response.detectDocumentTextModelVersion(),result);
    }
    private double coordinate(Float value){
        if(value==null || !Float.isFinite(value) || value<0 || value>1)throw new IllegalStateException("Geometría OCR inválida");
        return value.doubleValue();
    }
}
