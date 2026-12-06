
package com.example.demo.imagegeneration.controller;

import com.example.demo.attachments.dto.AttachmentResponse;
import com.example.demo.attachments.model.Attachment;
import com.example.demo.imagegeneration.dto.ImageGenerationRequest;
import com.example.demo.imagegeneration.service.ImageGenerationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/images")
public class ImageGenerationController {

    private final ImageGenerationService imageGenerationService;

    public ImageGenerationController(
            ImageGenerationService imageGenerationService
    ) {
        this.imageGenerationService = imageGenerationService;
    }

    @PostMapping("/generate")
    public ResponseEntity<AttachmentResponse> generateImage(
            @Valid @RequestBody ImageGenerationRequest request,
            Authentication authentication
    ) throws Exception {

        Attachment attachment = imageGenerationService.generateImage(
                request.credentialId(),
                request.modelId(),
                request.prompt(),
                request.quality(),
                request.aspectRatio(),
                request.style(),
                request.conversationId(),
                authentication
        );

        return ResponseEntity.ok(
                AttachmentResponse.from(attachment)
        );
    }
}
