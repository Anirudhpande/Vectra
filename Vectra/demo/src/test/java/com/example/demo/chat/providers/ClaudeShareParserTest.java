package com.example.demo.chat.providers;

import com.example.demo.chat.model.ImportedConversation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClaudeShareParserTest {
    @Test
    void parsesRepresentativeSnapshotAndPreservesOrderAndTimestamps() {
        String json = """
                {"title":"Claude test","chat_messages":[
                  {"sender":"human","text":"Hello","created_at":"2025-01-01T00:00:00Z"},
                  {"sender":"assistant","text":"Hi there","created_at":"2025-01-01T00:00:01Z"},
                  {"sender":"system","text":"hidden"}
                ]}
                """;
        ImportedConversation result = new ClaudeShareParser().parse(json);
        assertEquals("Claude test", result.title());
        assertEquals(2, result.messages().size());
        assertEquals("user", result.messages().get(0).role());
        assertEquals("assistant", result.messages().get(1).role());
        assertEquals("2025-01-01T00:00:01Z", result.messages().get(1).createdAt().toString());
    }
}
