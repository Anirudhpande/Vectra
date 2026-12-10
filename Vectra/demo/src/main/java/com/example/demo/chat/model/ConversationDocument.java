
package com.example.demo.chat.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "conversations")
public class ConversationDocument {

    @Id
    private String id;

    private String ownerId;

    private long compactedThroughSequence = -1;
    private String summary = "";
    private String title = "";

    private String titleStatus = "NOT_STARTED";
    private String titleSource = "DEFAULT";
    private boolean imported;
    private String importProvider;

    private long nextSequence = 0;

    private Instant createdAt;
    private Instant updatedAt;

    public ConversationDocument() {
    }

    public ConversationDocument(String id, String ownerId) {
        this.id = id;
        this.ownerId = ownerId;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getTitleStatus() {
        return titleStatus;
    }

    public void setTitleStatus(String titleStatus) {
        this.titleStatus = titleStatus;
    }

    public String getTitleSource() {
        return titleSource;
    }

    public void setTitleSource(String titleSource) {
        this.titleSource = titleSource;
    }

    public long getNextSequence() {
        return nextSequence;
    }

    public void setNextSequence(long nextSequence) {
        this.nextSequence = nextSequence;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean isImported() { return imported; }
    public void setImported(boolean imported) { this.imported = imported; }
    public String getImportProvider() { return importProvider; }
    public void setImportProvider(String importProvider) { this.importProvider = importProvider; }

    public long getCompactedThroughSequence() {
        return compactedThroughSequence;
    }

    public void setCompactedThroughSequence(
            long compactedThroughSequence
    ) {
        this.compactedThroughSequence = compactedThroughSequence;
    }
}
