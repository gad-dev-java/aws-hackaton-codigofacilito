package com.pasoclaro.api.web;

import com.pasoclaro.api.application.*;
import com.pasoclaro.api.web.dto.SessionRequests;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/sessions/{id}/answers")
public class AnswerController {
    private final AnswerService answers;
    public AnswerController(AnswerService answers) { this.answers=answers; }
    @PatchMapping("/{field}") public ResponseEntity<String> save(@PathVariable UUID id,@PathVariable String field,
            @Valid @RequestBody SessionRequests.Save request,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        return response(answers.save(id,field,request,key));
    }
    static ResponseEntity<String> response(IntentSupport.Reply reply) {
        var builder=ResponseEntity.status(reply.status()).contentType(MediaType.APPLICATION_JSON);
        if(reply.replayed()) builder.header("Idempotency-Replayed","true");
        return builder.body(reply.body());
    }
}
