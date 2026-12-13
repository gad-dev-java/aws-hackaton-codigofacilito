package com.pasoclaro.api.application;

import com.pasoclaro.common.session.Session;
import com.pasoclaro.common.form.FormTemplateVersion;
import com.pasoclaro.api.web.dto.SessionSnapshotResponse.Progress;
import org.springframework.stereotype.Component;

@Component
public class ProgressCalculator {
    public Progress calculate(Session session,FormTemplateVersion template) {
        int confirmed=0,required=0;
        String missing=null;
        for(var field:template.fields()) {
            var answer=session.answers().get(field.id());
            if(answer!=null && answer.confirmed()) {
                confirmed++;
                if(field.required()) required++;
            } else if(missing==null) missing=field.id();
        }
        boolean current=session.hasCurrentExport(template.assetHashes().get("form.pdf"));
        boolean review=missing==null || (required==5 && session.export()!=null);
        String step=current?"RESULT":review?"REVIEW":"FORM";
        return new Progress(step,step.equals("FORM")?missing:null,confirmed,required,6,5,required==5);
    }
}
