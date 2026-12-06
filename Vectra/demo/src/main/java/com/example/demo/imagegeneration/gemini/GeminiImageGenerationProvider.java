package com.example.demo.imagegeneration.gemini;

import com.example.demo.credentials.model.API;
import com.example.demo.credentials.service.CredentialResolver;
import com.example.demo.imagegeneration.core.GeneratedImage;
import com.example.demo.imagegeneration.core.ImageGenerationProvider;
import com.example.demo.imagegeneration.core.ImageModel;
import com.example.demo.imagegeneration.core.ImageModelProvider;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class GeminiImageGenerationProvider
        implements ImageGenerationProvider, ImageModelProvider {

    private static final String API_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/";

    private static final String MODELS_URL =
            "https://generativelanguage.googleapis.com/v1beta/models";

    private static final String DEFAULT_MODEL =
            "gemini-3-pro-image";

    private static final Set<String> SUPPORTED_QUALITIES =
            Set.of("low", "medium", "high", "auto");

    private static final Map<String, String> IMAGE_SIZES = Map.of(
            "low", "1K",
            "medium", "2K",
            "high", "4K",
            "auto", "1K"
    );

    private static final Set<String> SUPPORTED_ASPECT_RATIOS =
            Set.of(
                    "1:1", "2:3", "3:2", "3:4", "4:3",
                    "4:5", "5:4", "9:16", "16:9", "21:9"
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

    public GeminiImageGenerationProvider(
            CredentialResolver credentialResolver
    ) {
        this.credentialResolver = credentialResolver;

        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    // --------------------------------------------------
    // MODEL DISCOVERY
    // --------------------------------------------------

    @Override
    public List<ImageModel> getAvailableModels(API api) throws Exception {

        validateGeminiCredential(api);

        String apiKey = credentialResolver.decryptApiKey(api);

        List<ImageModel> imageModels = new ArrayList<>();
        String pageToken = null;

        do {
            String url = MODELS_URL + "?pageSize=1000";

            if (pageToken != null && !pageToken.isBlank()) {
                url += "&pageToken=" + URLEncoder.encode(
                        pageToken,
                        StandardCharsets.UTF_8
                );
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("x-goog-api-key", apiKey)
                    .GET()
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
                        "Gemini model discovery was interrupted",
                        exception
                );
            }

            if (response.statusCode() < 200 ||
                    response.statusCode() >= 300) {
                throw new Exception(
                        "Gemini model discovery failed: "
                                + extractErrorMessage(
                                response.body(),
                                response.statusCode()
                        )
                );
            }

            JsonObject json = JsonParser.parseString(response.body())
                    .getAsJsonObject();

            if (!json.has("models") ||
                    !json.get("models").isJsonArray()) {
                throw new Exception("Invalid Gemini models response");
            }

            JsonArray models = json.getAsJsonArray("models");

            for (int i = 0; i < models.size(); i++) {

                JsonObject model = models.get(i).getAsJsonObject();

                if (!model.has("name") ||
                        !model.has("supportedGenerationMethods")) {
                    continue;
                }

                String modelId = model.get("name")
                        .getAsString()
                        .replaceFirst("^models/", "");

                if (!isSupportedImageModel(modelId)) {
                    continue;
                }

                JsonArray methods = model.getAsJsonArray(
                        "supportedGenerationMethods"
                );

                boolean supportsGenerateContent = false;

                for (int j = 0; j < methods.size(); j++) {
                    if ("generateContent".equals(
                            methods.get(j).getAsString())) {
                        supportsGenerateContent = true;
                        break;
                    }
                }

                if (!supportsGenerateContent) {
                    continue;
                }

                String displayName = model.has("displayName")
                        ? model.get("displayName").getAsString()
                        : modelId;

                String description = model.has("description")
                        ? model.get("description").getAsString()
                        : "Gemini image generation model";

                imageModels.add(new ImageModel(
                        modelId,
                        displayName,
                        description
                ));
            }

            pageToken = json.has("nextPageToken")
                    && !json.get("nextPageToken").isJsonNull()
                    ? json.get("nextPageToken").getAsString()
                    : null;

        } while (pageToken != null && !pageToken.isBlank());

        return imageModels;
    }

    // --------------------------------------------------
    // SHARED MODEL VALIDATION
    // --------------------------------------------------

    private boolean isSupportedImageModel(String modelId) {

        if (modelId == null || modelId.isBlank()) {
            return false;
        }

        String normalized = modelId.toLowerCase(Locale.ROOT);

        return normalized.contains("image")
                || normalized.contains("banana");
    }

    private String resolveModelId(String modelId) {

        String resolved = (modelId == null || modelId.isBlank())
                ? DEFAULT_MODEL
                : modelId.trim();

        if (!isSupportedImageModel(resolved)) {
            throw new IllegalArgumentException(
                    "Unsupported Gemini image model: " + resolved
            );
        }

        return resolved;
    }

    // --------------------------------------------------
    // IMAGE GENERATION
    // --------------------------------------------------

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
        String resolvedAspectRatio = resolveAspectRatio(aspectRatio);

        // Gemini Flash Image models use 1K output.
        String resolvedImageSize =
                resolvedModelId.toLowerCase(Locale.ROOT).contains("lite")
                        || resolvedModelId.toLowerCase(Locale.ROOT)
                        .contains("flash-image")
                        ? "1K"
                        : IMAGE_SIZES.get(resolvedQuality);

        String enhancedPrompt = enhancePrompt(prompt, style);
        String apiKey = credentialResolver.decryptApiKey(api);

        JsonObject textPart = new JsonObject();
        textPart.addProperty("text", enhancedPrompt);

        JsonArray parts = new JsonArray();
        parts.add(textPart);

        JsonObject userContent = new JsonObject();
        userContent.addProperty("role", "user");
        userContent.add("parts", parts);

        JsonArray contents = new JsonArray();
        contents.add(userContent);

        JsonObject imageConfig = new JsonObject();
        imageConfig.addProperty("aspectRatio", resolvedAspectRatio);
        imageConfig.addProperty("imageSize", resolvedImageSize);

        JsonObject generationConfig = new JsonObject();
        generationConfig.add("responseModalities",
                createResponseModalities());
        generationConfig.add("imageConfig", imageConfig);

        JsonObject payload = new JsonObject();
        payload.add("contents", contents);
        payload.add("generationConfig", generationConfig);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        API_URL + resolvedModelId + ":generateContent"
                ))
                .timeout(Duration.ofMinutes(3))
                .header("x-goog-api-key", apiKey)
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
                    "Gemini image generation was interrupted",
                    exception
            );
        }

        if (response.statusCode() < 200 ||
                response.statusCode() >= 300) {

            handleGenerationError(
                    response.statusCode(),
                    response.body()
            );
        }

        return parseImageResponse(response.body());
    }

    // --------------------------------------------------
    // ERROR HANDLING
    // --------------------------------------------------

    private void handleGenerationError(
            int statusCode,
            String responseBody
    ) {

        String message = extractErrorMessage(
                responseBody,
                statusCode
        );

        String lowerMessage = message.toLowerCase(Locale.ROOT);

        boolean freeTierZeroQuota =
                lowerMessage.contains("free_tier")
                        && lowerMessage.contains("limit: 0");

        boolean billingRequired =
                lowerMessage.contains("billing")
                        || lowerMessage.contains("free tier")
                        || freeTierZeroQuota;

        if (billingRequired) {
            throw new ResponseStatusException(
                    HttpStatus.PAYMENT_REQUIRED,
                    "Gemini image generation requires a paid API plan. "
                            + "Enable billing for your Google AI project.",
                    null
            );
        }

        if (statusCode == 429) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Gemini image generation quota exceeded. "
                            + "Check your API usage and rate limits.",
                    null
            );
        }

        if (statusCode == 401 || statusCode == 403) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Gemini API access denied. Check your API key "
                            + "and project permissions.",
                    null
            );
        }

        throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Gemini image generation failed: " + message,
                null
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

    // --------------------------------------------------
    // REQUEST VALIDATION
    // --------------------------------------------------

    private void validateGeminiCredential(API api) {

        if (api == null ||
                !"gemini".equalsIgnoreCase(api.getProviderName())) {
            throw new IllegalArgumentException(
                    "A valid Gemini credential is required"
            );
        }
    }

    private void validateRequest(API api, String prompt) {

        validateGeminiCredential(api);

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

    private String resolveQuality(String quality) {

        String resolved = (quality == null || quality.isBlank())
                ? "medium"
                : quality.toLowerCase(Locale.ROOT);

        if (!SUPPORTED_QUALITIES.contains(resolved)) {
            throw new IllegalArgumentException(
                    "Unsupported image quality: " + resolved
            );
        }

        return resolved;
    }

    private String resolveAspectRatio(String aspectRatio) {

        String resolved = (aspectRatio == null || aspectRatio.isBlank())
                ? "1:1"
                : aspectRatio;

        if (!SUPPORTED_ASPECT_RATIOS.contains(resolved)) {
            throw new IllegalArgumentException(
                    "Unsupported Gemini image aspect ratio: " + resolved
            );
        }

        return resolved;
    }

    // --------------------------------------------------
    // PROMPT STYLES
    // --------------------------------------------------

    private String enhancePrompt(String prompt, String style) {

        if (style == null ||
                style.isBlank() ||
                "none".equalsIgnoreCase(style)) {
            return prompt;
        }

        String instruction = STYLE_INSTRUCTIONS.get(
                style.toLowerCase(Locale.ROOT)
        );

        if (instruction == null) {
            throw new IllegalArgumentException(
                    "Unsupported image style: " + style
            );
        }

        return prompt + "\n\nVisual style instructions: "
                + instruction;
    }

    // --------------------------------------------------
    // RESPONSE MODALITIES
    // --------------------------------------------------

    private JsonArray createResponseModalities() {

        JsonArray modalities = new JsonArray();
        modalities.add("TEXT");
        modalities.add("IMAGE");

        return modalities;
    }

    // --------------------------------------------------
    // IMAGE RESPONSE PARSING
    // --------------------------------------------------

    private GeneratedImage parseImageResponse(
            String responseBody
    ) throws Exception {

        JsonObject json;

        try {
            json = JsonParser.parseString(responseBody)
                    .getAsJsonObject();

        } catch (RuntimeException exception) {
            throw new Exception(
                    "Gemini returned an invalid image response",
                    exception
            );
        }

        if (!json.has("candidates") ||
                !json.get("candidates").isJsonArray()) {
            throw new Exception(
                    "Gemini response did not contain candidates"
            );
        }

        JsonArray candidates = json.getAsJsonArray("candidates");

        if (candidates.isEmpty() ||
                !candidates.get(0).isJsonObject()) {
            throw new Exception(
                    "Gemini did not generate an image"
            );
        }

        JsonObject candidate = candidates.get(0).getAsJsonObject();

        if (!candidate.has("content") ||
                !candidate.get("content").isJsonObject()) {
            throw new Exception(
                    "Gemini response did not contain content"
            );
        }

        JsonObject content = candidate.getAsJsonObject("content");

        if (!content.has("parts") ||
                !content.get("parts").isJsonArray()) {
            throw new Exception(
                    "Gemini response did not contain image parts"
            );
        }

        JsonArray parts = content.getAsJsonArray("parts");

        for (int i = 0; i < parts.size(); i++) {

            if (!parts.get(i).isJsonObject()) {
                continue;
            }

            JsonObject part = parts.get(i).getAsJsonObject();

            if (!part.has("inlineData") ||
                    !part.get("inlineData").isJsonObject()) {
                continue;
            }

            JsonObject inlineData =
                    part.getAsJsonObject("inlineData");

            if (!inlineData.has("data") ||
                    inlineData.get("data").isJsonNull()) {
                continue;
            }

            String base64Data =
                    inlineData.get("data").getAsString();

            String contentType = inlineData.has("mimeType")
                    ? inlineData.get("mimeType").getAsString()
                    : "image/png";

            if (!Set.of(
                    "image/png",
                    "image/jpeg",
                    "image/webp"
            ).contains(contentType)) {
                throw new Exception(
                        "Gemini returned an unsupported image format: "
                                + contentType
                );
            }

            byte[] imageBytes;

            try {
                imageBytes = Base64.getDecoder().decode(base64Data);

            } catch (IllegalArgumentException exception) {
                throw new Exception(
                        "Gemini returned invalid base64 image data",
                        exception
                );
            }

            if (imageBytes.length == 0) {
                throw new Exception(
                        "Gemini returned empty image data"
                );
            }

            String extension = switch (contentType) {
                case "image/jpeg" -> "jpg";
                case "image/webp" -> "webp";
                default -> "png";
            };

            return new GeneratedImage(
                    imageBytes,
                    contentType,
                    "vectra-generated-" + UUID.randomUUID()
                            + "." + extension
            );
        }

        throw new Exception(
                "Gemini completed the request but did not return an image"
        );
    }
}