package com.example.demo.chat.service;

import com.example.demo.chat.model.FetchedSharePage;
import com.example.demo.chat.model.ImportedConversation;
import com.example.demo.chat.providers.ChatGptShareParser;
import com.example.demo.chat.providers.ClaudeShareParser;
import com.example.demo.chat.providers.GeminiShareParser;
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
import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.security.MessageDigest;

@Service
public class ConversationImportService {
    private static final Logger log = LoggerFactory.getLogger(ConversationImportService.class);
    private static final Path CHATGPT_DEBUG_CAPTURE = Path.of("/tmp/vectra-chatgpt-debug.html");
    private final ShareProviderDetector detector;
    private final SharePageFetcher fetcher;
    private final ChatGptShareParser chatGptParser;
    private final ClaudeShareParser claudeParser;
    private final GeminiShareParser geminiParser;
    private final ConversationStore conversationStore;
    private final ImportAdmission importAdmission;
    @Value("${vectra.import.debug.capture-chatgpt:false}")
    private boolean captureChatGptResponse;

    public ConversationImportService(ShareProviderDetector detector, SharePageFetcher fetcher, ChatGptShareParser chatGptParser, ClaudeShareParser claudeParser, GeminiShareParser geminiParser, ConversationStore conversationStore, ImportAdmission importAdmission) {
        this.detector = detector; this.fetcher = fetcher; this.chatGptParser = chatGptParser; this.claudeParser = claudeParser; this.geminiParser = geminiParser; this.conversationStore = conversationStore; this.importAdmission = importAdmission;
    }
    public ImportResult importConversation(String shareUrl, Authentication authentication) {
        try (ImportAdmission.Permit ignored = importAdmission.acquire(authentication)) {
            return importConversationInternal(shareUrl, authentication);
        }
    }

    private ImportResult importConversationInternal(String shareUrl, Authentication authentication) {
        ShareProviderDetector.Provider provider = null;
        URI uri = null;
        URI fetchedUri = null;
        String normalizedShareId = null;
        try {
            provider = detector.detect(shareUrl);
            uri = detector.parse(shareUrl);
            ImportedConversation imported;
            if (provider == ShareProviderDetector.Provider.CLAUDE) {
                normalizedShareId = detector.shareId(uri);
                URI snapshot = URI.create("https://claude.ai/api/chat_snapshots/" + detector.shareId(uri));
                FetchedSharePage page = fetcher.fetch(snapshot);
                fetchedUri = page.finalUri();
                imported = claudeParser.parse(page.body());
            } else if (provider == ShareProviderDetector.Provider.CHATGPT) {
                normalizedShareId = detector.shareId(uri).toLowerCase(java.util.Locale.ROOT);
                FetchedSharePage page = fetcher.fetch(uri);
                fetchedUri = page.finalUri();
                logChatGptFetch(page);
                captureChatGptResponse(page);
                imported = chatGptParser.parse(page.body());
            } else if (provider == ShareProviderDetector.Provider.GEMINI) {
                // Short share.gemini.google links redirect to a canonical Gemini
                // share URL. The batchexecute RPC requires that canonical ID.
                FetchedSharePage sharePage = fetcher.fetch(uri);
                fetchedUri = sharePage.finalUri();
                String shareId = detector.shareId(fetchedUri);
                normalizedShareId = shareId;
                URI endpoint = URI.create("https://gemini.google.com/_/BardChatUi/data/batchexecute?rpcids=ujx1Bf&rt=c&source-path="
                        + java.net.URLEncoder.encode("/share/" + shareId, StandardCharsets.UTF_8));
                String inner = "[null,\"" + shareId + "\",[4]]";
                String request = "[[[\"ujx1Bf\",\"" + inner.replace("\\", "\\\\").replace("\"", "\\\"") + "\",null,\"generic\"]]]";
                String form = "f.req=" + java.net.URLEncoder.encode(request, java.nio.charset.StandardCharsets.UTF_8);
                FetchedSharePage page = fetcher.postForm(endpoint, form, "https://gemini.google.com/share/" + shareId);
                fetchedUri = page.finalUri();
                logGeminiFetch(page);
                imported = geminiParser.parse(page.body());
            } else {
                throw new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT, "Unsupported public share provider");
            }
            ConversationStore.Conversation conversation = conversationStore.createImportedConversation(authentication, imported.title(), provider.name(), normalizedShareId, imported.messages());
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

    public ImportResult importPastedText(String text, Authentication authentication) {
        try (ImportAdmission.Permit ignored = importAdmission.acquire(authentication)) {
            return importPastedTextInternal(text, authentication);
        }
    }

    private ImportResult importPastedTextInternal(String text, Authentication authentication) {
        if (text == null || text.isBlank()) throw new ConversationImportException(ConversationImportException.Kind.INVALID_URL, "Pasted conversation text is required");
        if (text.getBytes(StandardCharsets.UTF_8).length > 2 * 1024 * 1024) throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Pasted conversation text is too large");
        List<ImportedConversation.ImportedMessage> messages = new ArrayList<>();
        String role = null; StringBuilder content = new StringBuilder();
        for (String line : text.replace("\r\n", "\n").split("\n", -1)) {
            String nextRole = line.startsWith("User:") ? "user" : line.startsWith("Assistant:") ? "assistant" : null;
            if (nextRole != null) {
                if (role != null && !content.toString().isBlank()) messages.add(new ImportedConversation.ImportedMessage(role, content.toString().trim(), Instant.now()));
                role = nextRole; content.setLength(0); content.append(line.substring(line.indexOf(':') + 1).stripLeading());
            } else if (role != null) { if (content.length() > 0) content.append('\n'); content.append(line); }
        }
        if (role != null && !content.toString().isBlank()) messages.add(new ImportedConversation.ImportedMessage(role, content.toString().trim(), Instant.now()));
        if (messages.isEmpty()) throw new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT, "Use User: and Assistant: message labels");
        String identity;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            identity = java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
        ConversationStore.Conversation conversation = conversationStore.createImportedConversation(authentication, "Imported pasted conversation", "PASTED", identity, messages);
        return new ImportResult(conversation.getId(), "Imported pasted conversation", "PASTED", messages.size());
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

    private void logGeminiFetch(FetchedSharePage page) {
        String body = page.body() == null ? "" : page.body();
        String trimmed = body.stripLeading();
        log.info("Gemini import response provider=GEMINI host={} path={} status={} contentType={} bytes={} format={} prefix={} rpcEnvelope={} transcriptMarkers={}",
                page.finalUri().getHost(), redactedPath(page.finalUri()), page.statusCode(), page.contentType(),
                body.getBytes(StandardCharsets.UTF_8).length, responseFormat(body), trimmed.startsWith(")]}'"),
                body.contains("\"wrb.fr\""),
                body.contains("ujx1Bf"));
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
