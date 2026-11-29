package com.example.hospital_assistant.model;

import java.time.Instant;

public class ChatHistoryEntry {
    public String chatId;
    public String role;
    public String content;
    public Instant timestamp;

    public ChatHistoryEntry(String chatId, String role, String content, Instant timestamp) {
        this.chatId = chatId;
        this.role = role;
        this.content = content;
        this.timestamp = timestamp;
    }

    public ChatHistoryEntry(String role, String content, Instant timestamp) {
        this.chatId = null;
        this.role = role;
        this.content = content;
        this.timestamp = timestamp;
    }
}
