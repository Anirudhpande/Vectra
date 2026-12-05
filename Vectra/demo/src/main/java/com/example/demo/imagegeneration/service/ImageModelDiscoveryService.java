
package com.example.demo.imagegeneration.service;

import com.example.demo.credentials.model.API;
import com.example.demo.credentials.service.KeyService;
import com.example.demo.imagegeneration.core.ImageModel;
import com.example.demo.imagegeneration.openai.OpenAIImageGenerationProvider;
import com.example.demo.imagegeneration.gemini.GeminiImageGenerationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ImageModelDiscoveryService {

    private final KeyService keyService;
    private final OpenAIImageGenerationProvider openAIProvider;
    private final GeminiImageGenerationProvider geminiProvider;

    public ImageModelDiscoveryService(
            KeyService keyService,
            OpenAIImageGenerationProvider openAIProvider,
            GeminiImageGenerationProvider geminiProvider
    ) {
        this.keyService = keyService;
        this.openAIProvider = openAIProvider;
        this.geminiProvider = geminiProvider;
    }

    public List<ImageModel> getAvailableModels(
            String credentialId,
            Authentication authentication
    ) throws Exception {

        API api = keyService.exists(credentialId, authentication);

        if (api == null) {
            throw new IllegalArgumentException(
                    "Invalid or unauthorized API credential"
            );
        }

        String providerName = api.getProviderName();

        if ("openai".equalsIgnoreCase(providerName)) {
            return openAIProvider.getAvailableModels(api);
        }

        if ("gemini".equalsIgnoreCase(providerName)) {
            return geminiProvider.getAvailableModels(api);
        }

        throw new IllegalArgumentException(
                "Image model discovery is not supported for provider: "
                        + providerName
        );
    }
}
