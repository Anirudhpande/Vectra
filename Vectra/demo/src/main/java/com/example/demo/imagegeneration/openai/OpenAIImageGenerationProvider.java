
package com.example.demo.imagegeneration.openai;

import com.example.demo.credentials.model.API;
import com.example.demo.credentials.service.CredentialResolver;
import com.example.demo.imagegeneration.core.GeneratedImage;
import com.example.demo.imagegeneration.core.ImageGenerationProvider;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.example.demo.imagegeneration.core.ImageModel;
import com.example.demo.imagegeneration.core.ImageModelProvider;
import java.util.ArrayList;
import java.util.List;

@Component
public class OpenAIImageGenerationProvider
        implements ImageGenerationProvider, ImageModelProvider {

    private static final String GENERATIONS_URL =
            "https://api.openai.com/v1/images/generations";

    private static final String DEFAULT_MODEL =
            "gpt-image-2.6-flare";

    private static final Set<String> SUPPORTED_MODELS = Set.of(
            "gpt-image-1-mini",
            "gpt-image-1.5",
            "gpt-image-2",
            "gpt-image-2-2026-04-21",
            "gpt-image-2.5-sunburst",
            "gpt-image-2.5-sunburst-2026-09-08",
            "gpt-image-2.5-flare",
            "gpt-image-2.5-flare-2026-09-08",
            "gpt-image-2.6-sunburst",
            "gpt-image-2.6-flare",
            "chatgpt-image-latest"
    );

    private static final Set<String> SUPPORTED_QUALITIES =
            Set.of("low", "medium", "high", "auto");

    private static final Map<String, String> ASPECT_RATIO_SIZES =
            Map.of(
                    "1:1", "1024x1024",
                    "3:2", "1536x1024",
                    "2:3", "1024x1536"
            );

    private static final Map<String, String> STYLE_INSTRUCTIONS =
            Map.of(
                    "photographic",
                    "Create a photorealistic image with realistic textures, natural lighting and photographic detail.",

                    "anime",
                    "Use a detailed Japanese anime illustration style with expressive linework, cinematic lighting and rich colors.",

                    "3d",
                    "Render the scene as a high-quality 3D render with realistic materials, depth, detailed lighting and dimensional forms.",

                    "oil-painting",
                    "Use a traditional oil painting style with visible brushwork, layered pigments and artistic texture.",

                    "pixel-art",
                    "Render the scene in carefully composed pixel art with a deliberate pixel grid and a limited color palette.",

                    "watercolor",
                    "Use a watercolor painting style with soft color blending, translucent washes and organic brush textures."
            );

    private final HttpClient client;
    private final CredentialResolver credentialResolver;

    public OpenAIImageGenerationProvider(
            CredentialResolver credentialResolver
    ) {
        this.credentialResolver = credentialResolver;

        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }


    @Override
    public List<ImageModel> getAvailableModels(API api) throws Exception {

        if (api == null ||
                !"openai".equalsIgnoreCase(api.getProviderName())) {
            throw new IllegalArgumentException(
                    "A valid OpenAI credential is required"
            );
        }

        String apiKey = credentialResolver.decryptApiKey(api);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.openai.com/v1/models"))
                .timeout(Duration.ofSeconds(30))
                .header(
                        api.getAuthHeader(),
                        api.getAuthPrefix() + apiKey
                )
                .GET()
                .build();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() < 200 ||
                response.statusCode() >= 300) {
            throw new Exception(
                    "OpenAI model discovery failed: HTTP "
                            + response.statusCode()
            );
        }

        JsonObject json = JsonParser.parseString(response.body())
                .getAsJsonObject();

        if (!json.has("data") || !json.get("data").isJsonArray()) {
            throw new Exception("Invalid OpenAI models response");
        }

        List<ImageModel> models = new ArrayList<>();
        JsonArray data = json.getAsJsonArray("data");

        for (int i = 0; i < data.size(); i++) {

            JsonObject model = data.get(i).getAsJsonObject();

            if (!model.has("id")) {
                continue;
            }

            String modelId = model.get("id").getAsString();

            // Keep only known OpenAI image-generation model families.
            if (!modelId.startsWith("gpt-image-") &&
                    !modelId.equals("chatgpt-image-latest")) {
                continue;
            }

            String displayName = modelId
                    .replace("-", " ");

            models.add(new ImageModel(
                    modelId,
                    displayName,
                    "OpenAI image generation model"
            ));
        }

        return models;
    }


    @Override
    public GeneratedImage generate(
            API api,
            String modelId,
            String prompt,
            String quality,
            String aspectRatio,
            String style
    ) throws Exception {

        validateRequest(api, prompt);

        String resolvedModelId = resolveModelId(modelId);
        String resolvedQuality = resolveQuality(quality);
        String resolvedSize = resolveSize(aspectRatio);
        String enhancedPrompt = enhancePrompt(prompt, style);

        String apiKey = credentialResolver.decryptApiKey(api);

        JsonObject payload = new JsonObject();

        payload.addProperty("model", resolvedModelId);
        payload.addProperty("prompt", enhancedPrompt);
        payload.addProperty("n", 1);
        payload.addProperty("size", resolvedSize);
        payload.addProperty("quality", resolvedQuality);
        payload.addProperty("output_format", "png");

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(GENERATIONS_URL))
                .timeout(Duration.ofMinutes(3))
                .header(
                        api.getAuthHeader(),
                        api.getAuthPrefix() + apiKey
                )
                .header("Content-Type", "application/json")
                .POST(
                        HttpRequest.BodyPublishers.ofString(
                                payload.toString()
                        )
                )
                .build();

        HttpResponse<String> response;

        try {
            response = client.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw new Exception(
                    "OpenAI image generation was interrupted",
                    exception
            );
        }

        if (response.statusCode() < 200 ||
                response.statusCode() >= 300) {

            throw new Exception(
                    "OpenAI image generation failed: "
                            + extractErrorMessage(
                            response.body(),
                            response.statusCode()
                    )
            );
        }

        return parseImageResponse(response.body());
    }

    private void validateRequest(
            API api,
            String prompt
    ) {

        if (api == null) {
            throw new IllegalArgumentException(
                    "OpenAI credential is required"
            );
        }

        if (!"openai".equalsIgnoreCase(api.getProviderName())) {
            throw new IllegalArgumentException(
                    "This provider requires an OpenAI credential"
            );
        }

        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException(
                    "Image prompt cannot be empty"
            );
        }

        if (prompt.length() > 10000) {
            throw new IllegalArgumentException(
                    "Image prompt is too long"
            );
        }
    }

    private String resolveModelId(String modelId) {

        String resolved = (modelId == null || modelId.isBlank())
                ? DEFAULT_MODEL
                : modelId;

        if (!SUPPORTED_MODELS.contains(resolved)) {
            throw new IllegalArgumentException(
                    "Unsupported OpenAI image model: " + resolved
            );
        }

        return resolved;
    }

    private String resolveQuality(String quality) {

        String resolved = (quality == null || quality.isBlank())
                ? "medium"
                : quality.toLowerCase();

        if (!SUPPORTED_QUALITIES.contains(resolved)) {
            throw new IllegalArgumentException(
                    "Unsupported image quality: " + resolved
            );
        }

        return resolved;
    }

    private String resolveSize(String aspectRatio) {

        String resolved = (aspectRatio == null || aspectRatio.isBlank())
                ? "1:1"
                : aspectRatio;

        String size = ASPECT_RATIO_SIZES.get(resolved);

        if (size == null) {
            throw new IllegalArgumentException(
                    "Unsupported image aspect ratio: " + resolved
            );
        }

        return size;
    }

    private String enhancePrompt(
            String prompt,
            String style
    ) {

        if (style == null ||
                style.isBlank() ||
                "none".equalsIgnoreCase(style)) {
            return prompt;
        }

        String instruction = STYLE_INSTRUCTIONS.get(
                style.toLowerCase()
        );

        if (instruction == null) {
            throw new IllegalArgumentException(
                    "Unsupported image style: " + style
            );
        }

        return prompt + "\n\nVisual style instructions: "
                + instruction;
    }

    private GeneratedImage parseImageResponse(
            String responseBody
    ) throws Exception {

        JsonObject json;

        try {
            json = JsonParser.parseString(responseBody)
                    .getAsJsonObject();

        } catch (RuntimeException exception) {
            throw new Exception(
                    "OpenAI returned an invalid image response",
                    exception
            );
        }

        if (!json.has("data") ||
                !json.get("data").isJsonArray()) {
            throw new Exception(
                    "OpenAI response did not contain image data"
            );
        }

        JsonArray data = json.getAsJsonArray("data");

        if (data.isEmpty() ||
                !data.get(0).isJsonObject()) {
            throw new Exception(
                    "OpenAI did not generate an image"
            );
        }

        JsonObject image = data.get(0).getAsJsonObject();

        if (!image.has("b64_json") ||
                image.get("b64_json").isJsonNull()) {
            throw new Exception(
                    "OpenAI response did not contain base64 image data"
            );
        }

        byte[] imageBytes;

        try {
            imageBytes = Base64.getDecoder().decode(
                    image.get("b64_json").getAsString()
            );

        } catch (IllegalArgumentException exception) {
            throw new Exception(
                    "OpenAI returned invalid base64 image data",
                    exception
            );
        }

        return new GeneratedImage(
                imageBytes,
                "image/png",
                "vectra-generated-" + UUID.randomUUID() + ".png"
        );
    }

    private String extractErrorMessage(
            String responseBody,
            int statusCode
    ) {

        try {
            JsonObject json = JsonParser.parseString(responseBody)
                    .getAsJsonObject();

            if (json.has("error") &&
                    json.get("error").isJsonObject()) {

                JsonObject error = json.getAsJsonObject("error");

                if (error.has("message")) {
                    return error.get("message").getAsString();
                }
            }

        } catch (RuntimeException ignored) {
            // Do not expose arbitrary provider response bodies.
        }

        return "HTTP " + statusCode;
    }
}
