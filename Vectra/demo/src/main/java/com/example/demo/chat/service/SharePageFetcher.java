package com.example.demo.chat.service;

import com.example.demo.chat.model.FetchedSharePage;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

@Component
public class SharePageFetcher {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 3;
    private static final Set<String> HOSTS = Set.of("chatgpt.com", "claude.ai", "gemini.google.com", "share.gemini.google", "g.co");
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    public FetchedSharePage fetch(URI initialUri) {
        URI uri = initialUri;
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            validateDestination(uri);
            HttpRequest request = HttpRequest.newBuilder(uri).GET().timeout(Duration.ofSeconds(15))
                    // ChatGPT serves the public-share document to normal browser navigation.
                    // These do not carry a session or relax destination validation.
                    .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("Referer", "https://chatgpt.com/")
                    .build();
            try {
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                int status = response.statusCode();
                if (status >= 300 && status < 400) {
                    String location = response.headers().firstValue("Location").orElse(null);
                    close(response.body());
                    if (location == null) throw unavailable("Public conversation redirect was invalid");
                    uri = uri.resolve(location);
                    continue;
                }
                if (status == 401 || status == 403 || status == 404) { close(response.body()); throw unavailable("Public conversation is unavailable or not publicly shared").withUpstreamStatus(status).withHostname(uri.getHost()); }
                if (status < 200 || status >= 300) { close(response.body()); throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Unable to retrieve the public conversation").withUpstreamStatus(status).withHostname(uri.getHost()); }
                String contentType = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
                if (!isSupportedContentType(contentType)) { close(response.body()); throw new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT, "Public conversation returned an unsupported content type"); }
                long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);
                if (length > MAX_BYTES) { close(response.body()); throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Public conversation is too large to import"); }
                return new FetchedSharePage(uri, status, contentType, readBounded(response.body()));
            } catch (ConversationImportException exception) { throw exception;
            } catch (IOException | InterruptedException exception) {
                if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
                throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Unable to retrieve the public conversation", exception);
            }
        }
        throw unavailable("Public conversation redirected too many times");
    }

    public FetchedSharePage postForm(URI uri, String formBody, String referer) {
        validateDestination(uri);
        HttpRequest request = HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.ofString(formBody, StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                .header("Accept", "*/*")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                .header("Origin", "https://gemini.google.com")
                .header("Referer", referer == null ? "https://gemini.google.com/" : referer)
                .header("X-Same-Domain", "1")
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            if (status == 401 || status == 403 || status == 404) {
                close(response.body());
                throw unavailable("Gemini public conversation is unavailable").withUpstreamStatus(status).withHostname(uri.getHost());
            }
            if (status < 200 || status >= 300) {
                close(response.body());
                throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED,
                        "Gemini public conversation request failed").withUpstreamStatus(status).withHostname(uri.getHost());
            }
            String contentType = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
            long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (length > MAX_BYTES) { close(response.body()); throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Gemini response is too large to import"); }
            return new FetchedSharePage(uri, status, contentType, readBounded(response.body()));
        } catch (ConversationImportException exception) { throw exception;
        } catch (IOException | InterruptedException exception) {
            if (exception instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Unable to retrieve the Gemini public conversation", exception);
        }
    }

    private void validateDestination(URI uri) {
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !HOSTS.contains(host) || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) {
            throw new ConversationImportException(ConversationImportException.Kind.INVALID_URL, "Redirect target is not an approved public share host");
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) throw unavailable("Could not resolve public share host");
            for (InetAddress address : addresses) if (!isPublic(address)) throw unavailable("Public share host resolved to a blocked address");
        } catch (IOException exception) { throw unavailable("Could not resolve public share host"); }
    }
    private boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) return false;
        byte[] b = address.getAddress();
        if (b.length == 4) {
            int a = b[0] & 255, c = b[1] & 255, d = b[2] & 255;
            return !(a == 0 || a == 10 || a == 127 || (a == 100 && c >= 64 && c <= 127)
                    || (a == 169 && c == 254) || (a == 172 && c >= 16 && c <= 31)
                    || (a == 192 && c == 0)
                    || (a == 192 && c == 88 && d == 99) || (a == 192 && c == 168)
                    || (a == 198 && (c == 18 || c == 19)) || (a == 198 && c == 51 && d == 100)
                    || (a == 203 && c == 0 && d == 113) || a >= 240);
        }
        int first = b[0] & 255;
        boolean documentation = (b[0] & 255) == 0x20 && (b[1] & 255) == 0x01
                && (b[2] & 255) == 0x0d && (b[3] & 255) == 0xb8;
        boolean mappedIpv4 = first == 0 && (b[10] & 255) == 0xff && (b[11] & 255) == 0xff;
        return first != 0xfc && first != 0xfd && first != 0xfe && !documentation && !mappedIpv4;
    }
    private boolean isSupportedContentType(String value) {
        int separator = value.indexOf(';');
        String mediaType = (separator < 0 ? value : value.substring(0, separator)).trim();
        return "text/html".equals(mediaType) || "application/json".equals(mediaType);
    }
    private String readBounded(InputStream input) throws IOException {
        try (input) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Public conversation is too large to import");
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
    private void close(InputStream input) { try { input.close(); } catch (IOException ignored) { } }
    private ConversationImportException unavailable(String message) { return new ConversationImportException(ConversationImportException.Kind.UNAVAILABLE, message); }
}
