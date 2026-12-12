package com.pasoclaro.api.web;

import com.pasoclaro.api.application.ExportService;
import com.pasoclaro.api.web.dto.SessionRequests;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/sessions/{id}")
public class ExportController {
    private final ExportService exports;
    public ExportController(ExportService exports) { this.exports=exports; }
    @PostMapping("/export") public ResponseEntity<String> export(@PathVariable UUID id,
            @Valid @RequestBody SessionRequests.ExportRequest request,
            @RequestHeader(value="Idempotency-Key",required=false) String key) {
        return AnswerController.response(exports.export(id,request,key));
    }
    @GetMapping(value="/exports/{exportId}/content",produces="application/pdf")
    public ResponseEntity<byte[]> content(@PathVariable UUID id,@PathVariable UUID exportId) {
        byte[] bytes=exports.content(id,exportId);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).contentLength(bytes.length)
                .header("Content-Disposition","attachment; filename=\"inscripcion-taller-demo-v1.pdf\"").body(bytes);
    }
}
