package com.example.demo.chat.providers;

import com.example.demo.chat.model.ImportedConversation;
import com.example.demo.chat.service.ConversationImportException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Parses public ChatGPT share pages without executing their JavaScript. */
@Component
public class ChatGptShareParser {
    private static final Logger log = LoggerFactory.getLogger(ChatGptShareParser.class);
    private static final String DEFAULT_TITLE = "Imported ChatGPT conversation";

    public ImportedConversation parse(String html) {
        Document document = Jsoup.parse(html);
        // This is the verified payload shape captured from the failing public share page.
        ImportedConversation octane = parseOctaneTranscript(document);
        if (octane != null) {
            log.info("ChatGPT parser selected branch=OCTANE_MOBILE result=IMPORTED messages={}", octane.messages().size());
            return octane;
        }
        log.info("ChatGPT parser rejected branch=OCTANE_MOBILE reason={}", octaneRejection(document));
        ImportedConversation modern = parseReactFlight(document);
        if (modern != null) {
            log.info("ChatGPT parser selected branch=REACT_FLIGHT result=IMPORTED messages={}", modern.messages().size());
            return modern;
        }
        log.info("ChatGPT parser rejected branch=REACT_FLIGHT reason={}", reactFlightRejection(document));
        ImportedConversation post = parsePostShare(document);
        if (post != null) {
            log.info("ChatGPT parser selected branch=POST_SHARE result=IMPORTED messages={}", post.messages().size());
            return post;
        }
        log.info("ChatGPT parser rejected branch=POST_SHARE reason={}", postRejection(document));
        ImportedConversation legacy = parseLegacyShare(document);
        if (legacy != null) {
            log.info("ChatGPT parser selected branch=LEGACY_NEXT_DATA result=IMPORTED messages={}", legacy.messages().size());
            return legacy;
        }
        log.info("ChatGPT parser rejected branch=LEGACY_NEXT_DATA reason={}", legacyRejection(document));
        log.warn("ChatGPT parser rejected all supported payload branches");
        throw new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT,
                "The ChatGPT share page did not contain a supported conversation payload");
    }

    /** Safe structural information for import diagnostics; it never exposes page content. */
    public Diagnostics diagnose(String html) {
        Document document = Jsoup.parse(html == null ? "" : html);
        List<String> metadata = new ArrayList<>();
        for (Element script : document.select("script")) {
            String id = script.id().isBlank() ? "-" : script.id();
            String type = script.attr("type").isBlank() ? "text/javascript" : script.attr("type");
            metadata.add(id + ":" + type);
        }
        return new Diagnostics(document.select("script").size(), List.copyOf(metadata),
                document.selectFirst("script#octane-conversation-transcript") != null,
                jsonScriptStatus(document, "octane-conversation-transcript"),
                document.selectFirst("script#__WEB_MOBILE_DATA__") != null,
                jsonScriptStatus(document, "__WEB_MOBILE_DATA__"), reactFlightRejection(document),
                document.selectFirst("script#__NEXT_DATA__") != null,
                jsonScriptStatus(document, "__NEXT_DATA__"), html != null && html.contains("linear_conversation"));
    }

    public record Diagnostics(int scriptCount, List<String> scriptMetadata, boolean hasOctaneTranscript,
                              String octaneJsonStatus, boolean hasMobileData, String mobileJsonStatus,
                              String reactFlightStatus, boolean hasNextData, String nextDataJsonStatus,
                              boolean hasLinearConversation) { }

    private String reactFlightRejection(Document document) {
        JsonArray loader = extractLoaderPayload(document);
        if (loader == null) return "NO_REACT_FLIGHT_LOADER";
        JsonObject decoded = decodeLoader(loader);
        JsonObject loaderData = object(decoded, "loaderData");
        if (loaderData == null) return "LOADER_DATA_MISSING";
        JsonObject route = object(loaderData, "routes/share.$shareId.($action)");
        if (route == null) return "MODERN_SHARE_ROUTE_MISSING";
        JsonObject response = object(route, "serverResponse");
        if (response == null) return "SERVER_RESPONSE_MISSING";
        JsonObject data = object(response, "data");
        if (data == null) return "CONVERSATION_DATA_MISSING";
        if (object(data, "mapping") == null) return "MAPPING_MISSING";
        if (array(data, "linear_conversation") == null) return "LINEAR_CONVERSATION_MISSING";
        return "MODERN_PAYLOAD_PRESENT";
    }

    private String octaneRejection(Document document) {
        String transcript = jsonScriptStatus(document, "octane-conversation-transcript");
        if (!"JSON_OBJECT".equals(transcript)) return "OCTANE_" + transcript;
        String mobile = jsonScriptStatus(document, "__WEB_MOBILE_DATA__");
        if (!"JSON_OBJECT".equals(mobile)) return "MOBILE_" + mobile;
        JsonObject transcriptJson = scriptObject(document, "octane-conversation-transcript");
        JsonObject mobileJson = scriptObject(document, "__WEB_MOBILE_DATA__");
        if (array(transcriptJson, "rows") == null) return "TRANSCRIPT_ROWS_MISSING";
        JsonObject conversation = object(mobileJson, "conversation");
        if (conversation == null) return "MOBILE_CONVERSATION_MISSING";
        if (array(conversation, "messages") == null) return "MOBILE_MESSAGES_MISSING";
        return "OCTANE_PAYLOAD_PRESENT_BUT_NO_VISIBLE_MESSAGES";
    }

    private String postRejection(Document document) {
        JsonArray loader = extractLoaderPayload(document);
        if (loader == null) return "NO_REACT_FLIGHT_LOADER";
        JsonObject route = object(object(decodeLoader(loader), "loaderData"), "routes/s.$postId");
        return route == null ? "POST_SHARE_ROUTE_MISSING" : "POST_SHARE_PAYLOAD_PRESENT_BUT_NO_VISIBLE_MESSAGES";
    }

    private String legacyRejection(Document document) {
        String next = jsonScriptStatus(document, "__NEXT_DATA__");
        if (!"JSON_OBJECT".equals(next)) return next;
        JsonObject data = object(object(object(object(scriptObject(document, "__NEXT_DATA__"), "props"), "pageProps"), "serverResponse"), "data");
        if (data == null) return "LEGACY_DATA_MISSING";
        return array(data, "linear_conversation") == null ? "LEGACY_LINEAR_CONVERSATION_MISSING" : "LEGACY_PAYLOAD_PRESENT_BUT_NO_VISIBLE_MESSAGES";
    }

    private String jsonScriptStatus(Document document, String id) {
        Element script = document.selectFirst("script#" + id);
        if (script == null) return "MISSING";
        String payload = scriptPayload(script);
        if (payload.isBlank()) return "EMPTY";
        try {
            return JsonParser.parseString(payload).isJsonObject() ? "JSON_OBJECT" : "JSON_NON_OBJECT";
        } catch (RuntimeException ignored) { return "INVALID_JSON"; }
    }

    /** Current share pages expose a flattened React Flight loader, as used by ChatPeek. */
    private ImportedConversation parseReactFlight(Document document) {
        JsonArray loader = extractLoaderPayload(document);
        if (loader == null) return null;
        JsonObject decoded = decodeLoader(loader);
        JsonObject data = object(object(object(object(decoded, "loaderData"), "routes/share.$shareId.($action)"), "serverResponse"), "data");
        if (data == null) return null;
        return imported(text(data, "title", DEFAULT_TITLE), orderedMappedMessages(data), true);
    }

    private JsonArray extractLoaderPayload(Document document) {
        for (Element script : document.select("script")) {
            String source = script.data();
            int searchFrom = 0;
            while (source != null && (searchFrom = source.indexOf("streamController.enqueue(", searchFrom)) >= 0) {
                int argumentStart = searchFrom + "streamController.enqueue(".length();
                String chunk = javascriptStringArgument(source, argumentStart);
                searchFrom = argumentStart;
                if (chunk == null) continue;
                int arrayStart = chunk.indexOf('[');
                if (arrayStart < 0) continue;
                try {
                    JsonElement candidate = JsonParser.parseString(chunk.substring(arrayStart));
                    if (candidate.isJsonArray()) return candidate.getAsJsonArray();
                } catch (RuntimeException ignored) {
                    // This Flight chunk is not the flattened loader payload.
                }
            }
        }
        return null;
    }

    private String javascriptStringArgument(String source, int start) {
        int index = start;
        while (index < source.length() && Character.isWhitespace(source.charAt(index))) index++;
        if (index >= source.length() || source.charAt(index) != '"') return null;
        boolean escaped = false;
        for (int end = index + 1; end < source.length(); end++) {
            char current = source.charAt(end);
            if (escaped) escaped = false;
            else if (current == '\\') escaped = true;
            else if (current == '"') {
                try { return JsonParser.parseString(source.substring(index, end + 1)).getAsString(); }
                catch (RuntimeException ignored) { return null; }
            }
        }
        return null;
    }

    private JsonObject decodeLoader(JsonArray loader) {
        Map<Integer, JsonElement> resolved = new HashMap<>();
        JsonObject result = new JsonObject();
        for (int index = 1; index + 1 < loader.size(); index += 2) {
            JsonElement key = loader.get(index);
            if (key.isJsonPrimitive() && key.getAsJsonPrimitive().isString() && !result.has(key.getAsString())) {
                result.add(key.getAsString(), resolveLoaderValue(loader.get(index + 1), loader, resolved, new HashSet<>()));
            }
        }
        return result;
    }

    private JsonElement resolveLoaderValue(JsonElement value, JsonArray loader, Map<Integer, JsonElement> resolved, Set<Integer> resolving) {
        if (value == null || value.isJsonNull()) return JsonNull.INSTANCE;
        if (isLoaderReference(value, loader)) {
            int reference = value.getAsInt();
            if (resolved.containsKey(reference)) return resolved.get(reference);
            if (!resolving.add(reference)) return JsonNull.INSTANCE;
            JsonElement decoded = resolveLoaderValue(loader.get(reference), loader, resolved, resolving);
            resolving.remove(reference);
            resolved.put(reference, decoded);
            return decoded;
        }
        if (value.isJsonArray()) {
            JsonArray result = new JsonArray();
            for (JsonElement child : value.getAsJsonArray()) result.add(resolveLoaderValue(child, loader, resolved, new HashSet<>(resolving)));
            return result;
        }
        if (!value.isJsonObject()) return value.deepCopy();
        JsonObject result = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : value.getAsJsonObject().entrySet()) {
            String key = resolveLoaderKey(entry.getKey(), loader, resolved, resolving);
            result.add(key, resolveLoaderValue(entry.getValue(), loader, resolved, new HashSet<>(resolving)));
        }
        return result;
    }

    private boolean isLoaderReference(JsonElement value, JsonArray loader) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) return false;
        try {
            double number = value.getAsDouble();
            return number >= 0 && number == Math.rint(number) && number < loader.size();
        } catch (RuntimeException ignored) { return false; }
    }

    private String resolveLoaderKey(String key, JsonArray loader, Map<Integer, JsonElement> resolved, Set<Integer> resolving) {
        if (!key.matches("_\\d+")) return key;
        try {
            JsonElement decoded = resolveLoaderValue(loader.get(Integer.parseInt(key.substring(1))), loader, resolved, new HashSet<>(resolving));
            return decoded.isJsonPrimitive() && decoded.getAsJsonPrimitive().isString() ? decoded.getAsString() : key;
        } catch (RuntimeException ignored) { return key; }
    }

    /** Older pages pair an Octane transcript with body data in __WEB_MOBILE_DATA__. */
    private ImportedConversation parseOctaneTranscript(Document document) {
        JsonObject transcript = scriptObject(document, "octane-conversation-transcript");
        JsonObject mobile = scriptObject(document, "__WEB_MOBILE_DATA__");
        if (transcript == null || mobile == null) return null;
        JsonObject conversation = object(mobile, "conversation");
        JsonArray rows = array(transcript, "rows");
        if (conversation == null || rows == null) return null;
        Map<String, JsonObject> byId = new HashMap<>();
        JsonArray sourceMessages = array(conversation, "messages");
        if (sourceMessages != null) for (JsonElement source : sourceMessages) if (source.isJsonObject()) {
            JsonObject message = source.getAsJsonObject();
            byId.putIfAbsent(text(message, "id", ""), message);
        }
        List<ImportedConversation.ImportedMessage> messages = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement row : rows) {
            JsonObject frame = row.isJsonObject() ? object(row.getAsJsonObject(), "frame") : null;
            if (frame == null) continue;
            String id = text(frame, "id", "");
            String role = normalize(text(frame, "role", ""));
            JsonObject source = byId.get(id);
            String content = role.equals("user") ? text(frame, "text", "") : flattenMessage(source);
            if (content.isBlank()) content = flattenMessage(source);
            add(messages, seen, id, role, content, timestamp(source));
        }
        return imported(text(conversation, "title", text(transcript, "label", DEFAULT_TITLE)), messages, false);
    }

    /** ChatGPT's short-lived post share route, retained as a backwards-compatible fallback. */
    private ImportedConversation parsePostShare(Document document) {
        JsonArray loader = extractLoaderPayload(document);
        if (loader == null) return null;
        JsonObject decoded = decodeLoader(loader);
        JsonObject post = object(object(object(object(decoded, "loaderData"), "routes/s.$postId"), "postWithProfile"), "post");
        if (post == null) return null;
        List<ImportedConversation.ImportedMessage> messages = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JsonArray attachments = array(post, "attachments");
        if (attachments != null) for (JsonElement attachment : attachments) {
            JsonObject item = attachment.isJsonObject() ? attachment.getAsJsonObject() : null;
            if (item == null || !"message_slice".equals(text(item, "kind", ""))) continue;
            JsonArray slice = array(item, "messages");
            if (slice != null) for (JsonElement message : slice) addMessageObject(messages, seen, message);
        }
        return imported(text(post, "text", DEFAULT_TITLE), messages, true);
    }

    private ImportedConversation parseLegacyShare(Document document) {
        JsonObject nextData = scriptObject(document, "__NEXT_DATA__");
        JsonObject data = object(object(object(object(nextData, "props"), "pageProps"), "serverResponse"), "data");
        JsonArray linear = array(data, "linear_conversation");
        if (data == null || linear == null) return null;
        List<ImportedConversation.ImportedMessage> messages = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement node : linear) if (node.isJsonObject()) addMessageObject(messages, seen, node.getAsJsonObject().get("message"));
        return imported(text(data, "title", DEFAULT_TITLE), messages, true);
    }

    private List<ImportedConversation.ImportedMessage> orderedMappedMessages(JsonObject data) {
        JsonObject mapping = object(data, "mapping");
        JsonArray linear = array(data, "linear_conversation");
        List<ImportedConversation.ImportedMessage> messages = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (mapping == null || linear == null) return messages;
        for (JsonElement node : linear) {
            String nodeId = node.isJsonObject() ? text(node.getAsJsonObject(), "id", "") : "";
            JsonObject mapped = mapping.has(nodeId) && mapping.get(nodeId).isJsonObject() ? mapping.getAsJsonObject(nodeId) : null;
            if (mapped != null) addMessageObject(messages, seen, mapped.get("message"));
        }
        return messages;
    }

    private void addMessageObject(List<ImportedConversation.ImportedMessage> messages, Set<String> seen, JsonElement candidate) {
        if (candidate == null || !candidate.isJsonObject()) return;
        JsonObject message = candidate.getAsJsonObject();
        JsonObject author = object(message, "author");
        String role = normalize(author == null ? text(message, "role", "") : text(author, "role", ""));
        // A recipient other than "all" identifies an internal tool call, not a chat reply.
        String recipient = text(message, "recipient", "");
        if ("assistant".equals(role) && !recipient.isBlank() && !"all".equals(recipient)) return;
        add(messages, seen, text(message, "id", ""), role, flattenMessage(message), timestamp(message));
    }

    private ImportedConversation imported(String title, List<ImportedConversation.ImportedMessage> messages, boolean recognized) {
        if (messages.isEmpty()) {
            if (recognized) throw new ConversationImportException(ConversationImportException.Kind.EMPTY_CONVERSATION,
                    "The ChatGPT share page did not contain visible user or assistant messages");
            return null;
        }
        return new ImportedConversation(title == null || title.isBlank() ? DEFAULT_TITLE : title, List.copyOf(messages));
    }

    /** Keep only visible text/code; hidden reasoning, tool payloads, and editable context are omitted. */
    private String flattenMessage(JsonObject message) {
        if (message == null) return "";
        JsonElement content = message.get("content");
        if (content == null || content.isJsonNull()) return sourceMarkdown(message);
        if (content.isJsonPrimitive() && content.getAsJsonPrimitive().isString()) return content.getAsString();
        if (!content.isJsonObject()) return sourceMarkdown(message);
        JsonObject body = content.getAsJsonObject();
        String type = text(body, "content_type", text(body, "type", ""));
        if (Set.of("thoughts", "reasoning", "reasoning_recap", "tool_response", "model_editable_context").contains(type)) return "";
        JsonArray parts = array(body, "parts");
        if ("code".equals(type)) {
            String code = parts == null ? text(body, "text", "") : flattenParts(parts);
            String language = text(body, "language", "");
            return code.isBlank() ? "" : "```" + language + "\n" + code.trim() + "\n```";
        }
        String flattened = parts == null ? text(body, "text", "") : flattenParts(parts);
        return flattened.isBlank() ? sourceMarkdown(message) : flattened;
    }

    private String sourceMarkdown(JsonObject message) {
        JsonObject source = object(message, "source");
        return source == null ? "" : text(source, "markdown", "");
    }

    private String flattenParts(JsonArray parts) {
        List<String> visible = new ArrayList<>();
        for (JsonElement part : parts) {
            if (part.isJsonPrimitive() && part.getAsJsonPrimitive().isString()) visible.add(part.getAsString());
            else if (part.isJsonObject()) {
                String text = text(part.getAsJsonObject(), "text", "");
                if (!text.isBlank()) visible.add(text);
            }
        }
        return String.join("\n\n", visible).trim();
    }

    private void add(List<ImportedConversation.ImportedMessage> messages, Set<String> seen, String id, String role, String content, Instant time) {
        if (id == null || id.isBlank() || seen.contains(id) || !(role.equals("user") || role.equals("assistant")) || content == null || content.isBlank()) return;
        seen.add(id);
        messages.add(new ImportedConversation.ImportedMessage(role, content.trim(), time));
    }

    private JsonObject scriptObject(Document document, String id) {
        Element script = document.selectFirst("script#" + id);
        String payload = scriptPayload(script);
        if (payload.isBlank()) return null;
        try {
            JsonElement parsed = JsonParser.parseString(payload);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (RuntimeException ignored) { return null; }
    }

    private String scriptPayload(Element script) {
        if (script == null) return "";
        String data = script.data();
        // Jsoup normally exposes JSON script contents as data. wholeText is a safe fallback
        // for script nodes emitted with an unusual MIME type.
        return data == null || data.isBlank() ? script.wholeText() : data;
    }

    private JsonObject object(JsonObject object, String key) {
        return object == null || !object.has(key) || !object.get(key).isJsonObject() ? null : object.getAsJsonObject(key);
    }

    private JsonArray array(JsonObject object, String key) {
        return object == null || !object.has(key) || !object.get(key).isJsonArray() ? null : object.getAsJsonArray(key);
    }

    private String text(JsonObject object, String key, String fallback) {
        try { return object != null && object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : fallback; }
        catch (RuntimeException ignored) { return fallback; }
    }

    private String normalize(String role) { return "human".equalsIgnoreCase(role) ? "user" : role == null ? "" : role.toLowerCase(); }

    private Instant timestamp(JsonObject object) {
        if (object == null) return null;
        try {
            JsonElement seconds = object.get("create_time");
            if (seconds != null && seconds.isJsonPrimitive() && seconds.getAsJsonPrimitive().isNumber()) return Instant.ofEpochMilli((long) (seconds.getAsDouble() * 1000));
            JsonElement createdAt = object.get("createdAt");
            return createdAt == null || !createdAt.isJsonPrimitive() ? null : Instant.parse(createdAt.getAsString());
        } catch (RuntimeException ignored) { return null; }
    }
}
