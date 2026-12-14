package com.pasoclaro.common.form;
import com.pasoclaro.common.session.Session;
/** The same written-form progress rules apply after prepared or generated guide readiness. */
public record FormProgress(String currentStep,String currentFieldId,int confirmedFields,int confirmedRequiredFields,
        int totalFields,int totalRequiredFields,boolean canExport){
    public static FormProgress calculate(Session session,FormTemplateVersion template){
        int confirmed=0,required=0;String missing=null;
        for(var field:template.fields()){
            var answer=session.answers().get(field.id());
            if(answer!=null && answer.confirmed()){confirmed++;if(field.required())required++;}
            else if(missing==null)missing=field.id();
        }
        if(!session.guideReady())return new FormProgress("PREPARATION",null,confirmed,required,6,5,false);
        boolean current=session.hasCurrentExport(template.assetHashes().get("form.pdf"));
        boolean review=missing==null || (required==5 && session.export()!=null);
        String step=current?"RESULT":review?"REVIEW":"FORM";
        return new FormProgress(step,"FORM".equals(step)?missing:null,confirmed,required,6,5,required==5);
    }
}
