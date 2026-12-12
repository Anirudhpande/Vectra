package com.example.demo.chat.service;

import com.example.demo.chat.model.FetchedSharePage;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

@Component
public class SharePageFetcher {
    private final int maxBytes;
    private static final int MAX_REDIRECTS = 3;
    private static final Set<String> HOSTS = Set.of("chatgpt.com", "claude.ai", "gemini.google.com", "share.gemini.google", "g.co");

    public SharePageFetcher() { this(16 * 1024 * 1024); }

    @Autowired
    public SharePageFetcher(@Value("${vectra.import.max-response-bytes:16777216}") int maxBytes) {
        if (maxBytes < 1024) throw new IllegalArgumentException("Import response limit must be at least 1024 bytes");
        this.maxBytes = maxBytes;
    }

    public FetchedSharePage fetch(URI initialUri) {
        URI uri = initialUri;
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            Resolution resolution = validateDestination(uri);
            try (CloseableHttpClient client = clientFor(resolution)) {
                HttpGet request = new HttpGet(uri);
                request.setHeader("User-Agent", userAgent());
                request.setHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8");
                request.setHeader("Accept-Language", "en-US,en;q=0.9");
                request.setHeader("Referer", "https://chatgpt.com/");
                try (CloseableHttpResponse response = client.execute(request)) {
                    int status = response.getCode();
                    if (status >= 300 && status < 400) {
                        var header = response.getFirstHeader("Location");
                        if (header == null) throw unavailable("Public conversation redirect was invalid");
                        uri = uri.resolve(header.getValue()); continue;
                    }
                    if (status == 401 || status == 403 || status == 404) throw unavailable("Public conversation is unavailable or not publicly shared").withUpstreamStatus(status).withHostname(uri.getHost());
                    if (status < 200 || status >= 300) throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Unable to retrieve the public conversation").withUpstreamStatus(status).withHostname(uri.getHost());
                    String type = headerValue(response, "Content-Type");
                    if (!isSupportedContentType(type)) throw new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT, "Public conversation returned an unsupported content type");
                    return new FetchedSharePage(uri, status, type, readBounded(response.getEntity()));
                }
            } catch (ConversationImportException e) { throw e; }
            catch (IOException e) { throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Unable to retrieve the public conversation", e); }
        }
        throw unavailable("Public conversation redirected too many times");
    }

    public FetchedSharePage postForm(URI uri, String formBody, String referer) {
        Resolution resolution = validateDestination(uri);
        try (CloseableHttpClient client = clientFor(resolution)) {
            HttpPost request = new HttpPost(uri);
            request.setEntity(new StringEntity(formBody, StandardCharsets.UTF_8));
            request.setHeader("User-Agent", userAgent()); request.setHeader("Accept", "*/*");
            request.setHeader("Accept-Language", "en-US,en;q=0.9"); request.setHeader("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            request.setHeader("Origin", "https://gemini.google.com"); request.setHeader("Referer", referer == null ? "https://gemini.google.com/" : referer); request.setHeader("X-Same-Domain", "1");
            try (CloseableHttpResponse response = client.execute(request)) {
                int status = response.getCode();
                if (status == 401 || status == 403 || status == 404) throw unavailable("Gemini public conversation is unavailable").withUpstreamStatus(status).withHostname(uri.getHost());
                if (status < 200 || status >= 300) throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Gemini public conversation request failed").withUpstreamStatus(status).withHostname(uri.getHost());
                return new FetchedSharePage(uri, status, headerValue(response, "Content-Type"), readBounded(response.getEntity()));
            }
        } catch (ConversationImportException e) { throw e; }
        catch (IOException e) { throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED, "Unable to retrieve the Gemini public conversation", e); }
    }

    CloseableHttpClient clientFor(Resolution resolution) {
        var manager = PoolingHttpClientConnectionManagerBuilder.create().setDnsResolver(new PinnedResolver(resolution.host(), resolution.addresses())).setMaxConnTotal(1).setMaxConnPerRoute(1).build();
        var config = RequestConfig.custom().setConnectTimeout(Timeout.ofSeconds(8)).setResponseTimeout(Timeout.ofSeconds(15)).setConnectionRequestTimeout(Timeout.ofSeconds(8)).build();
        return HttpClients.custom().setConnectionManager(manager).setDefaultRequestConfig(config).disableRedirectHandling().build();
    }

    private Resolution validateDestination(URI uri) {
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !HOSTS.contains(host) || uri.getUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443)) throw new ConversationImportException(ConversationImportException.Kind.INVALID_URL, "Redirect target is not an approved public share host");
        try { InetAddress[] addresses = InetAddress.getAllByName(host); if (addresses.length == 0) throw unavailable("Could not resolve public share host"); for (InetAddress a : addresses) if (!isPublic(a)) throw unavailable("Public share host resolved to a blocked address"); return new Resolution(host, addresses); }
        catch (UnknownHostException e) { throw unavailable("Could not resolve public share host"); }
    }
    private boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b=a.getAddress(); if (b.length==4) { int x=b[0]&255,y=b[1]&255,z=b[2]&255; return !(x==0||x==10||x==127||(x==100&&y>=64&&y<=127)||(x==169&&y==254)||(x==172&&y>=16&&y<=31)||(x==192&&y==0)||(x==192&&y==168)||(x==198&&(y==18||y==19))||(x==198&&y==51&&z==100)||(x==203&&y==0&&z==113)||x>=240); }
        boolean doc=(b[0]&255)==0x20&&(b[1]&255)==1&&(b[2]&255)==0x0d&&(b[3]&255)==0xb8; boolean mapped=(b[0]|b[1]|b[2]|b[3]|b[4]|b[5]|b[6]|b[7]|b[8]|b[9])==0&&(b[10]&255)==255&&(b[11]&255)==255;
        return (b[0]&255)!=0xfc&&(b[0]&255)!=0xfd&&(b[0]&255)!=0xfe&&!doc&&!mapped;
    }
    private boolean isSupportedContentType(String v) { int i=v.indexOf(';'); String m=(i<0?v:v.substring(0,i)).trim(); return "text/html".equals(m)||"application/json".equals(m); }
    private String readBounded(HttpEntity entity) throws IOException { if (entity == null) return ""; if (entity.getContentLength() > maxBytes) throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED,"Public conversation is too large to import"); try (InputStream in=entity.getContent()) { byte[] b=in.readNBytes(maxBytes+1); if (b.length>maxBytes) throw new ConversationImportException(ConversationImportException.Kind.FETCH_FAILED,"Public conversation is too large to import"); return new String(b, StandardCharsets.UTF_8); } }
    private String headerValue(CloseableHttpResponse response, String name) { var h=response.getFirstHeader(name); return h == null ? "" : h.getValue().toLowerCase(Locale.ROOT); }
    private String userAgent() { return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"; }
    private ConversationImportException unavailable(String m) { return new ConversationImportException(ConversationImportException.Kind.UNAVAILABLE,m); }
    record Resolution(String host, InetAddress[] addresses) {}
    static final class PinnedResolver implements DnsResolver {
        private final String host; private final InetAddress[] addresses;
        PinnedResolver(String host, InetAddress[] addresses) { this.host=host; this.addresses=addresses.clone(); }
        public InetAddress[] resolve(String requested) throws UnknownHostException { if (!host.equalsIgnoreCase(requested)) throw new UnknownHostException(requested); return addresses.clone(); }
        public String resolveCanonicalHostname(String requested) throws UnknownHostException { if (!host.equalsIgnoreCase(requested)) throw new UnknownHostException(requested); return host; }
    }
}
