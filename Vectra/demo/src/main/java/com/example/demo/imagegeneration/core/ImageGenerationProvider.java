package com.example.demo.imagegeneration.core;

import com.example.demo.credentials.model.API;

public interface ImageGenerationProvider {

    GeneratedImage generate(
            API api,
            String modelId,
            String prompt,
            String quality,
            String aspectRatio,
            String style
    ) throws Exception;
}