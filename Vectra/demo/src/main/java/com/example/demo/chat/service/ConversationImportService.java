package com.example.demo.chat.service;

import com.example.demo.chat.model.FetchedSharePage;
import com.example.demo.chat.model.ImportedConversation;
import com.example.demo.chat.providers.ChatGptShareParser;
import com.example.demo.chat.providers.ClaudeShareParser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class ConversationImportService {
    private static final Logger log = LoggerFactory.getLogger(ConversationImportService.class);
    private static final Path CHATGPT_DEBUG_CAPTURE = Path.of("/tmp/vectra-chatgpt-debug.html");
    private final ShareProviderDetector detector;
    private final SharePageFetcher fetcher;
    private final ChatGptShareParser chatGptParser;
    private final ClaudeShareParser claudeParser;
    private final ConversationStore conversationStore;
    @Value("${vectra.import.debug.capture-chatgpt:false}")
    private boolean captureChatGptResponse;

    public ConversationImportService(ShareProviderDetector detector, SharePageFetcher fetcher, ChatGptShareParser chatGptParser, ClaudeShareParser claudeParser, ConversationStore conversationStore) {
        this.detector = detector; this.fetcher = fetcher; this.chatGptParser = chatGptParser; this.claudeParser = claudeParser; this.conversationStore = conversationStore;
    }
    public ImportResult importConversation(String shareUrl, Authentication authentication) {
        ShareProviderDetector.Provider provider = null;
        URI uri = null;
        URI fetchedUri = null;
        try {
            provider = detector.detect(shareUrl);
            uri = detector.parse(shareUrl);
            ImportedConversation imported;
            if (provider == ShareProviderDetector.Provider.CLAUDE) {
                URI snapshot = URI.create("https://claude.ai/api/chat_snapshots/" + detector.shareId(uri));
                FetchedSharePage page = fetcher.fetch(snapshot);
                fetchedUri = page.finalUri();
                imported = claudeParser.parse(page.body());
            } else if (provider == ShareProviderDetector.Provider.CHATGPT) {
                FetchedSharePage page = fetcher.fetch(uri);
                fetchedUri = page.finalUri();
                logChatGptFetch(page);
                captureChatGptResponse(page);
                imported = chatGptParser.parse(page.body());
            } else {
                throw new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT,
                        "Gemini public share imports are not yet supported because its public payload format could not be verified safely");
            }
            ConversationStore.Conversation conversation = conversationStore.createImportedConversation(authentication, imported.title(), provider.name(), imported.messages());
            return new ImportResult(conversation.getId(), imported.title(), provider.name(), imported.messages().size());
        } catch (ConversationImportException exception) {
            exception.withProvider(provider == null ? "UNKNOWN" : provider.name())
                    .withHostname((fetchedUri == null ? uri : fetchedUri) == null ? null : (fetchedUri == null ? uri : fetchedUri).getHost());
            log.warn("Conversation import failed provider={}, stage={}, host={}, upstreamStatus={}, exception={}, code={}, message={}",
                    exception.getProvider(), exception.getStage(), exception.getHostname(), exception.getUpstreamStatus(),
                    exception.getClass().getSimpleName(), exception.getCode(), exception.getMessage());
            throw exception;
        } catch (RuntimeException exception) {
            ConversationImportException wrapped = new ConversationImportException(ConversationImportException.Kind.PERSISTENCE_FAILED,
                    "Unable to complete the conversation import", exception)
                    .withProvider(provider == null ? "UNKNOWN" : provider.name())
                    .withHostname((fetchedUri == null ? uri : fetchedUri) == null ? null : (fetchedUri == null ? uri : fetchedUri).getHost());
            log.error("Conversation import failed provider={}, stage=PERSISTENCE, host={}, exception={}",
                    wrapped.getProvider(), wrapped.getHostname(), exception.getClass().getSimpleName());
            throw wrapped;
        }
    }

    private void logChatGptFetch(FetchedSharePage page) {
        ChatGptShareParser.Diagnostics diagnostics = chatGptParser.diagnose(page.body());
        log.info("ChatGPT import response provider=CHATGPT host={} path={} status={} contentType={} bytes={} format={} scripts={} scriptMetadata={} octane={} octaneJson={} mobile={} mobileJson={} flight={} nextData={} nextDataJson={} linearConversation={}",
                page.finalUri().getHost(), redactedPath(page.finalUri()), page.statusCode(), page.contentType(),
                page.body().getBytes(StandardCharsets.UTF_8).length, responseFormat(page.body()), diagnostics.scriptCount(),
                diagnostics.scriptMetadata(), diagnostics.hasOctaneTranscript(), diagnostics.octaneJsonStatus(),
                diagnostics.hasMobileData(), diagnostics.mobileJsonStatus(), diagnostics.reactFlightStatus(),
                diagnostics.hasNextData(), diagnostics.nextDataJsonStatus(), diagnostics.hasLinearConversation());
    }

    private void captureChatGptResponse(FetchedSharePage page) {
        if (!captureChatGptResponse) return;
        try {
            Files.writeString(CHATGPT_DEBUG_CAPTURE, page.body(), StandardCharsets.UTF_8);
            log.info("ChatGPT import diagnostic capture saved path={} bytes={}", CHATGPT_DEBUG_CAPTURE,
                    page.body().getBytes(StandardCharsets.UTF_8).length);
        } catch (IOException exception) {
            log.warn("ChatGPT import diagnostic capture failed path={} exception={}", CHATGPT_DEBUG_CAPTURE,
                    exception.getClass().getSimpleName());
        }
    }

    private String responseFormat(String body) {
        String trimmed = body == null ? "" : body.stripLeading();
        if (trimmed.startsWith("<")) return "HTML";
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return "JSON";
        return "OTHER";
    }

    private String redactedPath(URI uri) {
        String path = uri.getPath();
        if (path == null || path.isBlank() || "/".equals(path)) return "/";
        int lastSlash = path.lastIndexOf('/');
        return (lastSlash <= 0 ? "" : path.substring(0, lastSlash)) + "/[redacted]";
    }
    public record ImportResult(String conversationId, String title, String provider, int messageCount) { }
}
