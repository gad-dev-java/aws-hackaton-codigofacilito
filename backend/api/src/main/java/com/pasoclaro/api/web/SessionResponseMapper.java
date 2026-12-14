package com.pasoclaro.api.web;

import com.pasoclaro.api.web.dto.SessionSnapshotResponse;
import com.pasoclaro.api.web.dto.SessionSnapshotResponse.*;
import com.pasoclaro.common.form.FormTemplateVersion;
import com.pasoclaro.common.form.PreparedGuide;
import com.pasoclaro.common.session.Export;
import com.pasoclaro.common.session.Session;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class SessionResponseMapper {
    private final com.pasoclaro.api.config.DemoProperties config;
    public SessionResponseMapper(com.pasoclaro.api.config.DemoProperties config){this.config=config;}
    public SessionSnapshotResponse snapshot(
            Session session, FormTemplateVersion template, PreparedGuide guide, Progress progress) {
        var form = new FormDefinition(template.templateId(), template.templateVersion(), template.title(),
                template.language(), template.pageCount(), template.demoNotice(), template.fields());
        var apiGuide = new Guide(guide.status(), guide.origin(), guide.documentId(), guide.items());
        boolean current=session.hasCurrentExport(template.assetHashes().get("form.pdf"));
        var export = session.export() == null ? null
                : new ExportState(current ? "READY" : "OUTDATED", export(session, session.export()));
        return new SessionSnapshotResponse(session.sessionId(), !session.guideReady() ? "PREPARING" : current ? "COMPLETED" : "ACTIVE",
                session.revision(), session.createdAt(), session.updatedAt(), Instant.ofEpochSecond(session.expiresAt()),
                form, new InputSource(session.inputMode(), session.activeDocument()), apiGuide, session.answers(), progress, export, session.guideReady()?null:config.http().pollIntervalSeconds());
    }
    public ExportResource export(Session session, Export export) {
        return new ExportResource(export.exportId(), export.revision(), export.downloadPath(session.sessionId()),
                export.mediaType(), export.fileName(), export.createdAt(), export.expiresAt());
    }
}
