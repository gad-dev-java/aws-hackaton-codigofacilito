package com.pasoclaro.api.web;
import com.pasoclaro.api.application.DocumentService;
import com.pasoclaro.api.web.dto.DocumentRequests;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/sessions/{id}")
public class DocumentController {
    private final DocumentService documents;
    public DocumentController(DocumentService documents){this.documents=documents;}
    @PostMapping("/upload") public ResponseEntity<String> upload(@PathVariable UUID id,@Valid @RequestBody DocumentRequests.Upload request,
            @RequestHeader(value="Idempotency-Key",required=false) String key){
        return AnswerController.response(documents.authorize(id,request,key));
    }
    @PostMapping("/analysis/retry") public ResponseEntity<String> retry(@PathVariable UUID id,@Valid @RequestBody DocumentRequests.Retry request,
            @RequestHeader(value="Idempotency-Key",required=false) String key){
        return AnswerController.response(documents.retry(id,request,key));
    }

    @PostMapping("/example") public ResponseEntity<String> example(@PathVariable UUID id,@Valid @RequestBody DocumentRequests.Example request,
            @RequestHeader(value="Idempotency-Key",required=false) String key){
        return AnswerController.response(documents.example(id,request,key));
    }

}
