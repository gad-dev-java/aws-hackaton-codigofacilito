package com.pasoclaro.common.form;
import java.util.List;
/** Generic explanations: no session, document, object reference or response data. */
public record GeneratedGuide(String templateId,String templateVersion,String language,List<Item> items){
    public GeneratedGuide{items=List.copyOf(items);}
    public record Item(String fieldId,String instructionId,String explanation){
        @Override public String toString(){return "GuideItem[field="+fieldId+"]";}
    }
    @Override public String toString(){return "GeneratedGuide[template="+templateId+"/"+templateVersion+",items="+items.size()+"]";}
}
