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
import java.util.List;

@Component
public class ClaudeShareParser {
    public ImportedConversation parse(String json) {
        JsonObject root;
        try { root = JsonParser.parseString(json).getAsJsonObject(); }
        catch (RuntimeException exception) { throw unsupported(); }
        JsonArray messages = findMessages(root);
        if (messages == null) throw unsupported();
        List<ImportedConversation.ImportedMessage> result = new ArrayList<>();
        for (JsonElement element : messages) {
            if (!element.isJsonObject()) continue;
            JsonObject message = element.getAsJsonObject();
            String role = normalize(string(message, "sender", string(message, "role", "")));
            String content = string(message, "text", string(message, "content", ""));
            if ((role.equals("user") || role.equals("assistant")) && !content.isBlank()) {
                result.add(new ImportedConversation.ImportedMessage(role, content.trim(), timestamp(message)));
            }
        }
        if (result.isEmpty()) throw new ConversationImportException(ConversationImportException.Kind.EMPTY_CONVERSATION, "No importable messages were found in the Claude share");
        return new ImportedConversation(string(root, "title", "Imported Claude conversation"), List.copyOf(result));
    }
    private JsonArray findMessages(JsonObject root) {
        for (String key : List.of("chat_messages", "messages")) if (root.has(key) && root.get(key).isJsonArray()) return root.getAsJsonArray(key);
        for (JsonElement element : root.asMap().values()) if (element.isJsonObject()) { JsonArray found = findMessages(element.getAsJsonObject()); if (found != null) return found; }
        return null;
    }
    private String string(JsonObject object, String key, String fallback) { try { return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : fallback; } catch (RuntimeException ignored) { return fallback; } }
    private String normalize(String role) { return "human".equalsIgnoreCase(role) ? "user" : role == null ? "" : role.toLowerCase(); }
    private Instant timestamp(JsonObject object) { try { String value = string(object, "created_at", string(object, "createdAt", "")); return value.isBlank() ? null : Instant.parse(value); } catch (RuntimeException ignored) { return null; } }
    private ConversationImportException unsupported() { return new ConversationImportException(ConversationImportException.Kind.UNSUPPORTED_FORMAT, "Unsupported Claude public share format"); }
}
