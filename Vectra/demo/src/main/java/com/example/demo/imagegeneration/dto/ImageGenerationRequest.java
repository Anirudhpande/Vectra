
package com.example.demo.imagegeneration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ImageGenerationRequest(

        @NotBlank
        String credentialId,

        @NotBlank
        String modelId,

        @NotBlank
        @Size(max = 10000)
        String prompt,

        @Pattern(regexp = "low|medium|high|auto")
        String quality,

        @Pattern(regexp = "1:1|3:2|2:3")
        String aspectRatio,

        @Pattern(regexp = "none|photographic|anime|3d|oil-painting|pixel-art|watercolor")
        String style,

        String conversationId
) {}
