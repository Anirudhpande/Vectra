package com.example.demo.chat.providers;

import com.example.demo.chat.model.ImportedConversation;
import com.example.demo.chat.service.ConversationImportException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class GeminiShareParser {
    public ImportedConversation parse(String response) {
        JsonArray payload = decodeEnvelope(response);
        JsonArray root = payload.size() > 0 && payload.get(0).isJsonArray() ? payload.get(0).getAsJsonArray() : null;
        if (root == null) throw unsupported("Gemini response did not contain conversation data");
        JsonArray turns = arrayAt(root, 1);
        if (turns == null) throw unsupported("Gemini response did not contain conversation turns");

        String title = stringAt(root, 2, 1);
        Instant createdAt = timestampAt(root, 4);
        List<ImportedConversation.ImportedMessage> messages = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonElement turnElement : turns) {
            if (!turnElement.isJsonArray()) continue;
            JsonArray turn = turnElement.getAsJsonArray();
            add(messages, seen, "user", stringAt(turn, 2, 0, 0), createdAt);
            add(messages, seen, "assistant", stringAt(turn, 3, 0, 0, 1, 0), createdAt);
        }
        if (messages.isEmpty()) throw unsupported("Gemini share data contained no readable messages");
        return new ImportedConversation(title == null || title.isBlank() ? "Imported Gemini conversation" : title, List.copyOf(messages));
    }

    private JsonArray decodeEnvelope(String text) {
        if (text == null || text.isBlank()) throw unsupported("Gemini response was empty");
        String body = text.startsWith(")]}'") ? text.substring(text.indexOf('\n') + 1) : text;
        int offset = 0;
        boolean rpcEnvelopeFound = false;
        while (offset < body.length()) {
            while (offset < body.length() && Character.isWhitespace(body.charAt(offset))) offset++;
            int newline = body.indexOf('\n', offset);
            if (newline < 0) break;
            String lengthText = body.substring(offset, newline).trim();
            int length;
            try { length = Integer.parseInt(lengthText); } catch (NumberFormatException ignored) { offset = newline + 1; continue; }
            int start = newline + 1;
            if (length < 0) throw unsupported("Gemini response frame was truncated");

            // Batchexecute lengths are normally JavaScript UTF-16 character counts,
            // but a few proxies/transcoders have been observed to preserve byte
            // counts instead. Try both boundaries without weakening validation.
            int utf16End = start + length;
            int byteEnd = utf8End(body, start, length);
            int nextOffset = -1;
            for (int end : new int[]{utf16End, utf16End - 1, utf16End - 2, byteEnd, byteEnd - 1, byteEnd - 2}) {
                if (end < start || end > body.length() || end == nextOffset) continue;
                String frame = body.substring(start, end);
                try {
                    JsonElement parsed = JsonParser.parseString(frame);
                    JsonArray envelope = findRpcEnvelope(parsed);
                    if (envelope != null) rpcEnvelopeFound = true;
                    JsonArray decoded = decodePayload(envelope);
                    if (decoded != null) return decoded;
                    nextOffset = end;
                } catch (RuntimeException ignored) {
                    // Try the alternate boundary before moving to the next frame.
                }
            }
            if (nextOffset < 0) {
                nextOffset = utf16End > start && utf16End <= body.length() ? utf16End : byteEnd;
            }
            if (nextOffset <= offset || nextOffset > body.length()) throw unsupported("Gemini response frame was truncated");
            offset = nextOffset;
        }
        // Some Google responses use a byte length while the decoded Java string
        // contains escaped Unicode. As a safe fallback, inspect complete JSON
        // lines only; this never accepts arbitrary HTML or unframed text.
        for (String line : body.split("\\R")) {
            String candidate = line.strip();
            if (!candidate.startsWith("[")) continue;
            try {
                JsonArray envelope = findRpcEnvelope(JsonParser.parseString(candidate));
                if (envelope != null) {
                    rpcEnvelopeFound = true;
                    JsonArray decoded = decodePayload(envelope);
                    if (decoded != null) return decoded;
                }
            } catch (RuntimeException ignored) { }
        }
        if (rpcEnvelopeFound) {
            throw unsupported("Gemini batchexecute returned no conversation payload; the share may be unavailable or require a current public-share route");
        }
        throw unsupported("Gemini response did not contain a valid batchexecute envelope");
    }

    private JsonArray decodePayload(JsonArray envelope) {
        if (envelope == null || envelope.size() <= 2 || envelope.get(2).isJsonNull()) return null;
        JsonElement inner = envelope.get(2);
        if (inner.isJsonArray()) return inner.getAsJsonArray();
        if (inner.isJsonPrimitive() && inner.getAsJsonPrimitive().isString()) {
            JsonElement decoded = JsonParser.parseString(inner.getAsString());
            return decoded.isJsonArray() ? decoded.getAsJsonArray() : null;
        }
        return null;
    }

    private int utf8End(String value, int start, int byteLength) {
        if (byteLength < 0) return -1;
        int bytes = 0;
        int index = start;
        while (index < value.length() && bytes < byteLength) {
            int codePoint = value.codePointAt(index);
            bytes += Character.charCount(codePoint) == 1 && codePoint <= 0x7f ? 1
                    : codePoint <= 0x7ff ? 2
                    : codePoint <= 0xffff ? 3 : 4;
            index += Character.charCount(codePoint);
        }
        return bytes == byteLength ? index : -1;
    }

    private JsonArray findRpcEnvelope(JsonElement parsed) {
        if (parsed == null || parsed.isJsonNull()) return null;
        if (parsed.isJsonArray()) {
            JsonArray array = parsed.getAsJsonArray();
            if (array.size() > 1 && "wrb.fr".equals(string(array, 0)) && "ujx1Bf".equals(string(array, 1))) return array;
            for (JsonElement child : array) { JsonArray found = findRpcEnvelope(child); if (found != null) return found; }
        } else if (parsed.isJsonObject()) {
            for (JsonElement child : parsed.getAsJsonObject().asMap().values()) { JsonArray found = findRpcEnvelope(child); if (found != null) return found; }
        }
        return null;
    }

    private void add(List<ImportedConversation.ImportedMessage> messages, Set<String> seen, String role, String content, Instant createdAt) {
        if (content == null || content.isBlank() || !seen.add(role + "\u0000" + content.trim())) return;
        messages.add(new ImportedConversation.ImportedMessage(role, content.trim(), createdAt));
    }

    private JsonArray arrayAt(JsonArray root, int index) { return root != null && index < root.size() && root.get(index).isJsonArray() ? root.get(index).getAsJsonArray() : null; }
    private String stringAt(JsonArray root, int... path) {
        JsonElement value = at(root, path);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }
    private Instant timestampAt(JsonArray root, int index) {
        JsonElement value = index < root.size() ? root.get(index) : null;
        try {
            if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) return Instant.ofEpochMilli((long) (value.getAsDouble() * 1000));
            if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) return Instant.parse(value.getAsString());
        } catch (RuntimeException ignored) { }
        return null;
    }
    private JsonElement at(JsonArray root, int... path) {
        JsonElement current = root;
        for (int index : path) {
            if (current == null || !current.isJsonArray() || index < 0 || index >= current.getAsJsonArray().size()) return null;
            current = current.getAsJsonArray().get(index);
        }
        return current;
    }
    private String string(JsonArray array, int index) { return index < array.size() && array.get(index).isJsonPrimitive() ? array.get(index).getAsString() : null; }
    private ConversationImportException unsupported(String message) { return new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT, message); }
}
