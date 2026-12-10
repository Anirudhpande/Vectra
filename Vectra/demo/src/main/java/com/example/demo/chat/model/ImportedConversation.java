package com.example.demo.chat.model;

import java.time.Instant;
import java.util.List;

public record ImportedConversation(String title, List<ImportedMessage> messages) {
    public record ImportedMessage(String role, String content, Instant createdAt) { }
}
