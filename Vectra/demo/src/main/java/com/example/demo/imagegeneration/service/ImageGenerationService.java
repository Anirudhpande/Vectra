
package com.example.demo.imagegeneration.service;

import com.example.demo.attachments.model.Attachment;
import com.example.demo.attachments.service.AttachmentService;
import com.example.demo.credentials.model.API;
import com.example.demo.credentials.service.KeyService;
import com.example.demo.imagegeneration.core.GeneratedImage;
import com.example.demo.imagegeneration.openai.OpenAIImageGenerationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
public class ImageGenerationService {

    private final KeyService keyService;
    private final AttachmentService attachmentService;
    private final OpenAIImageGenerationProvider openAIProvider;

    public ImageGenerationService(
            KeyService keyService,
            AttachmentService attachmentService,
            OpenAIImageGenerationProvider openAIProvider
    ) {
        this.keyService = keyService;
        this.attachmentService = attachmentService;
        this.openAIProvider = openAIProvider;
    }

    public Attachment generateImage(
            String credentialId,
            String modelId,
            String prompt,
            String quality,
            String aspectRatio,
            String style,
            String conversationId,
            Authentication authentication
    ) throws Exception {

        API api = keyService.exists(credentialId, authentication);

        if (api == null) {
            throw new IllegalArgumentException(
                    "Invalid or unauthorized API credential"
            );
        }

        if (!"openai".equalsIgnoreCase(api.getProviderName())) {
            throw new IllegalArgumentException(
                    "Image generation currently supports OpenAI only"
            );
        }

        GeneratedImage generatedImage = openAIProvider.generate(
                api,
                modelId,
                prompt,
                quality,
                aspectRatio,
                style
        );

        return attachmentService.storeGeneratedImage(
                generatedImage.data(),
                api.getOwnerId(),
                conversationId,
                generatedImage.filename(),
                generatedImage.contentType()
        );
    }
}
