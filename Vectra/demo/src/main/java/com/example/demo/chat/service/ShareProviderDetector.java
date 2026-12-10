
package com.example.demo.chat.service;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

@Component
public class ShareProviderDetector {

    public enum Provider {
        CHATGPT,
        CLAUDE,
        GEMINI
    }

    public Provider detect(String shareUrl) {
        URI uri = parse(shareUrl);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();

        if (host.equals("chatgpt.com")
                && Pattern.matches("/share/[a-fA-F0-9-]+/?", path)) {
            return Provider.CHATGPT;
        }

        if (host.equals("claude.ai")
                && Pattern.matches("/share/[a-fA-F0-9-]+/?", path)) {
            return Provider.CLAUDE;
        }

        if ((host.equals("gemini.google.com")
                && Pattern.matches("/share/[a-zA-Z0-9_-]+/?", path))
                || (host.equals("share.gemini.google")
                && Pattern.matches("/[a-zA-Z0-9_-]+/?", path))
                || (host.equals("g.co")
                && Pattern.matches("/gemini/share/[a-zA-Z0-9_-]+/?", path))) {
            return Provider.GEMINI;
        }

        throw new ConversationImportException(ConversationImportException.Kind.INVALID_URL,
                "Unsupported or invalid public share URL");
    }

    public URI parse(String shareUrl) {
        if (shareUrl == null || shareUrl.isBlank()) {
            throw new ConversationImportException(ConversationImportException.Kind.INVALID_URL, "Share URL is required");
        }
        try {
            URI uri = URI.create(shareUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
                throw new ConversationImportException(ConversationImportException.Kind.INVALID_URL,
                        "Only valid HTTPS public share URLs are allowed");
            }
            return uri;
        } catch (IllegalArgumentException exception) {
            throw new ConversationImportException(ConversationImportException.Kind.INVALID_URL, "Invalid share URL");
        }
    }

    public String shareId(URI uri) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        while (path.endsWith("/") && !path.isEmpty()) path = path.substring(0, path.length() - 1);
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }
}
