package com.pasoclaro.api.application;
import com.pasoclaro.common.session.Session;
import com.pasoclaro.common.form.*;
import com.pasoclaro.api.web.dto.SessionSnapshotResponse.Progress;
import org.springframework.stereotype.Component;
@Component
public class ProgressCalculator {
    public Progress calculate(Session session,FormTemplateVersion template){
        var p=FormProgress.calculate(session,template);
        return new Progress(p.currentStep(),p.currentFieldId(),p.confirmedFields(),p.confirmedRequiredFields(),
            p.totalFields(),p.totalRequiredFields(),p.canExport());
    }
}
