package com.pasoclaro.api.web;

import com.pasoclaro.api.application.SessionService;
import com.pasoclaro.api.application.SessionLifecycleService;
import com.pasoclaro.api.web.dto.*;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/sessions")
public class SessionController {
    private final SessionService sessions;
    private final SessionLifecycleService lifecycle;
    public SessionController(SessionService sessions,SessionLifecycleService lifecycle) { this.sessions=sessions;this.lifecycle=lifecycle; }
    @PostMapping public ResponseEntity<SessionSnapshotResponse.Created> create(@Valid @RequestBody SessionRequests.Create request) {
        var created=sessions.create(request.inputMode());
        return ResponseEntity.created(URI.create("/api/v1/sessions/"+created.session().sessionId())).body(created);
    }
    @GetMapping("/{id}") public SessionSnapshotResponse get(@PathVariable UUID id) { return sessions.get(id); }
    @DeleteMapping("/{id}") public ResponseEntity<Void> delete(@PathVariable UUID id) {
        lifecycle.delete(id);return ResponseEntity.noContent().build();
    }
}
