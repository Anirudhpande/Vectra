package com.example.demo.chat.controller;

import com.example.demo.chat.dto.ConversationImportErrorResponse;
import com.example.demo.chat.dto.ConversationImportRequest;
import com.example.demo.chat.dto.ConversationImportResponse;
import com.example.demo.chat.dto.ConversationTextImportRequest;
import com.example.demo.chat.service.ConversationImportException;
import com.example.demo.chat.service.ConversationImportService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ConversationImportController {
    private final ConversationImportService importService;
    public ConversationImportController(ConversationImportService importService) { this.importService = importService; }

    @PostMapping("/api/chats/import")
    public ResponseEntity<?> importConversation(@RequestBody ConversationImportRequest request, Authentication authentication) {
        if (request == null || request.getShareUrl() == null || request.getShareUrl().isBlank()) {
            return ResponseEntity.badRequest().body(new ConversationImportErrorResponse(
                    "INVALID_SHARE_URL", "shareUrl is required", "DETECTION"
            ));
        }
        try {
            ConversationImportService.ImportResult result = importService.importConversation(request.getShareUrl(), authentication);
            return ResponseEntity.ok(new ConversationImportResponse(result.conversationId(), result.title(), result.provider(), result.messageCount(), "IMPORTED"));
        } catch (ConversationImportException exception) {
            return ResponseEntity.status(exception.getStatus()).body(new ConversationImportErrorResponse(
                    exception.getCode(), exception.getMessage(), exception.getStage().name()
            ));
        }
    }

    @PostMapping("/api/chats/import/text")
    public ResponseEntity<?> importText(@RequestBody ConversationTextImportRequest request, Authentication authentication) {
        if (request == null || request.getText() == null || request.getText().isBlank()) {
            return ResponseEntity.badRequest().body(new ConversationImportErrorResponse("INVALID_PASTE", "text is required", "DETECTION"));
        }
        try {
            ConversationImportService.ImportResult result = importService.importPastedText(request.getText(), authentication);
            return ResponseEntity.ok(new ConversationImportResponse(result.conversationId(), result.title(), result.provider(), result.messageCount(), "IMPORTED"));
        } catch (ConversationImportException exception) {
            return ResponseEntity.status(exception.getStatus()).body(new ConversationImportErrorResponse(exception.getCode(), exception.getMessage(), exception.getStage().name()));
        }
    }
}
