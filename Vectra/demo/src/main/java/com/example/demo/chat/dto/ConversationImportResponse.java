package com.example.demo.chat.dto;

public record ConversationImportResponse(String conversationId, String title, String provider, int messageCount, String status) { }
