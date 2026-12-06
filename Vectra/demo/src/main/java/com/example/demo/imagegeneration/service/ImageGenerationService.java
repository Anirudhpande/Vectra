
package com.example.demo.imagegeneration.service;

import com.example.demo.attachments.model.Attachment;
import com.example.demo.attachments.service.AttachmentService;
import com.example.demo.credentials.model.API;
import com.example.demo.credentials.service.KeyService;
import com.example.demo.imagegeneration.core.GeneratedImage;
import com.example.demo.imagegeneration.openai.OpenAIImageGenerationProvider;
import com.example.demo.imagegeneration.gemini.GeminiImageGenerationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
public class ImageGenerationService {

    private final KeyService keyService;
    private final AttachmentService attachmentService;
    private final OpenAIImageGenerationProvider openAIProvider;
    private final GeminiImageGenerationProvider geminiProvider;

    public ImageGenerationService(
            KeyService keyService,
            AttachmentService attachmentService,
            OpenAIImageGenerationProvider openAIProvider,
            GeminiImageGenerationProvider geminiProvider
    ) {
        this.keyService = keyService;
        this.attachmentService = attachmentService;
        this.openAIProvider = openAIProvider;
        this.geminiProvider = geminiProvider;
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

        String providerName = api.getProviderName();

        GeneratedImage generatedImage;

        if ("openai".equalsIgnoreCase(providerName)) {

            generatedImage = openAIProvider.generate(
                    api, modelId, prompt, quality, aspectRatio, style
            );

        } else if ("gemini".equalsIgnoreCase(providerName)) {

            generatedImage = geminiProvider.generate(
                    api, modelId, prompt, quality, aspectRatio, style
            );

        } else {
            throw new IllegalArgumentException(
                    "Image generation is not supported for provider: "
                            + providerName
            );
        }

        return attachmentService.storeGeneratedImage(
                generatedImage.data(),
                api.getOwnerId(),
                conversationId,
                generatedImage.filename(),
                generatedImage.contentType()
        );
    }
}
