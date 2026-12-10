package com.example.demo.chat.providers;

import com.example.demo.chat.model.ImportedConversation;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GeminiShareParserTest {
    private final GeminiShareParser parser = new GeminiShareParser();

    @Test void decodesFramingTitleTurnsAndTimestamp() {
        ImportedConversation conversation = parser.parse(fixture());

        assertEquals("Gemini fixture", conversation.title());
        assertEquals(4, conversation.messages().size());
        assertEquals("user", conversation.messages().get(0).role());
        assertEquals("What is Java?", conversation.messages().get(0).content());
        assertEquals("assistant", conversation.messages().get(1).role());
        assertEquals("Java is a programming language.", conversation.messages().get(1).content());
        assertEquals("```java\nclass Demo {}\n```", conversation.messages().get(3).content());
        assertEquals("2023-11-14T22:13:20Z", conversation.messages().get(0).createdAt().toString());
    }

    @Test void rejectsMalformedOrEmptyResponses() {
        assertThrows(RuntimeException.class, () -> parser.parse("not a batchexecute response"));
        JsonArray emptyRoot = new JsonArray();
        emptyRoot.add(new JsonArray());
        assertThrows(RuntimeException.class, () -> parser.parse(frame(emptyRoot)));
    }

    private String fixture() {
        JsonArray turns = new JsonArray();
        turns.add(turn("What is Java?", "Java is a programming language."));
        turns.add(turn("Show code", "```java\nclass Demo {}\n```"));
        turns.add(turn("Show code", "```java\nclass Demo {}\n```"));
        JsonArray root = new JsonArray();
        root.add(JsonNull.INSTANCE); root.add(turns);
        JsonArray metadata = new JsonArray(); metadata.add(JsonNull.INSTANCE); metadata.add("Gemini fixture");
        root.add(metadata); root.add(JsonNull.INSTANCE); root.add(1700000000L);
        JsonArray payload = new JsonArray(); payload.add(root);
        return frame(payload);
    }

    private JsonArray turn(String user, String assistant) {
        JsonArray turn = new JsonArray();
        JsonArray userPath = new JsonArray(); JsonArray userText = new JsonArray(); userText.add(user); userPath.add(userText);
        JsonArray assistantPath = new JsonArray(); JsonArray assistantOuter = new JsonArray(); JsonArray assistantContent = new JsonArray(); assistantContent.add(assistant);
        JsonArray assistantSlot = new JsonArray(); assistantSlot.add(JsonNull.INSTANCE); assistantSlot.add(assistantContent); assistantOuter.add(assistantSlot); assistantPath.add(assistantOuter);
        turn.add(JsonNull.INSTANCE); turn.add(JsonNull.INSTANCE); turn.add(userPath); turn.add(assistantPath);
        return turn;
    }

    private String frame(JsonArray payload) {
        JsonArray envelope = new JsonArray(); envelope.add("wrb.fr"); envelope.add("ujx1Bf"); envelope.add(payload.toString());
        JsonArray framed = new JsonArray(); framed.add(envelope);
        String content = framed.toString();
        return ")]}'\n" + content.length() + "\n" + content;
    }
}
