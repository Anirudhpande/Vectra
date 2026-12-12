package com.example.demo.chat.service;

import com.example.demo.chat.model.Message;
import com.example.demo.chat.model.StoredMessage;
import com.example.demo.chat.model.ConversationDocument;
import com.example.demo.chat.model.ConversationSummary;
import com.example.demo.user.model.User;
import com.example.demo.auth.service.CurrentUserService;
import com.example.demo.chat.repository.ConversationRepository;
import com.example.demo.chat.repository.StoredMessageRepository;
import com.example.demo.chat.model.ImportedConversation;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class ConversationStore {

    private final ConversationRepository conversationRepository;
    private final StoredMessageRepository messageRepository;
    private final CurrentUserService currentUserService;
    private final int maxImportedMessages;
    private final int maxImportedMessageBytes;
    private final long maxImportedContentBytes;

    public ConversationStore(
            ConversationRepository conversationRepository,
            StoredMessageRepository messageRepository,
            CurrentUserService currentUserService,
            @Value("${vectra.import.max-messages:10000}") int maxImportedMessages,
            @Value("${vectra.import.max-message-bytes:1048576}") int maxImportedMessageBytes,
            @Value("${vectra.import.max-content-bytes:33554432}") long maxImportedContentBytes
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.currentUserService = currentUserService;
        this.maxImportedMessages = maxImportedMessages;
        this.maxImportedMessageBytes = maxImportedMessageBytes;
        this.maxImportedContentBytes = maxImportedContentBytes;
    }

    // Create conversation for authenticated user
    public Conversation createConversation(Authentication authentication) {

        User currentUser = currentUserService.getCurrentUser(authentication);
        String id = UUID.randomUUID().toString();

        ConversationDocument document =
                new ConversationDocument(id, currentUser.getId());

        conversationRepository.save(document);

        return new Conversation(id, currentUser.getId());
    }

    private void validateImportSize(List<ImportedConversation.ImportedMessage> messages) {
        if (messages == null || messages.size() > maxImportedMessages) {
            throw new ConversationImportException(ConversationImportException.Kind.IMPORT_TOO_LARGE, "Imported conversation exceeds the maximum message count");
        }
        long total = 0;
        for (ImportedConversation.ImportedMessage message : messages) {
            long bytes = message == null || message.content() == null ? 0 : message.content().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (bytes > maxImportedMessageBytes) throw new ConversationImportException(ConversationImportException.Kind.IMPORT_TOO_LARGE, "Imported message exceeds the maximum message size");
            total = Math.addExact(total, bytes);
            if (total > maxImportedContentBytes) throw new ConversationImportException(ConversationImportException.Kind.IMPORT_TOO_LARGE, "Imported conversation exceeds the maximum content size");
        }
    }

    public Conversation createImportedConversation(
            Authentication authentication,
            String title,
            String provider,
            String shareId,
            List<ImportedConversation.ImportedMessage> messages
    ) {
        User currentUser = currentUserService.getCurrentUser(authentication);
        validateImportSize(messages);
        ConversationDocument existing = conversationRepository
                .findByOwnerIdAndImportProviderAndImportShareId(currentUser.getId(), provider, shareId)
                .orElse(null);
        if (existing != null && "COMPLETED".equals(existing.getImportStatus())) {
            return new Conversation(existing.getId(), currentUser.getId());
        }
        if (existing != null && "FAILED".equals(existing.getImportStatus())) {
            messageRepository.deleteByConversationId(existing.getId());
            conversationRepository.delete(existing);
            existing = null;
        }
        if (existing != null) {
            throw new IllegalStateException("An import for this conversation is already in progress");
        }
        String id = UUID.randomUUID().toString();
        ConversationDocument document = new ConversationDocument(id, currentUser.getId());
        document.setTitle(title == null || title.isBlank() ? "Imported conversation" : title.trim());
        document.setTitleSource("IMPORT");
        document.setTitleStatus("IMPORTED");
        document.setImported(true);
        document.setImportProvider(provider);
        document.setImportShareId(shareId);
        document.setImportStatus("PENDING");
        // Conversation timestamps describe when Vectra imported it. Preserve
        // source timestamps only on individual StoredMessage records.
        Instant importTime = Instant.now();
        document.setCreatedAt(importTime);
        document.setUpdatedAt(importTime);
        try {
            conversationRepository.save(document);
        } catch (DuplicateKeyException duplicate) {
            ConversationDocument concurrent = conversationRepository
                    .findByOwnerIdAndImportProviderAndImportShareId(currentUser.getId(), provider, shareId)
                    .orElseThrow(() -> duplicate);
            return new Conversation(concurrent.getId(), currentUser.getId());
        }
        try {
            long sequence = 0;
            for (ImportedConversation.ImportedMessage message : messages) {
                messageRepository.save(new StoredMessage(UUID.randomUUID().toString(), id, sequence++, message.role(), message.content(), message.createdAt()));
            }
            document.setNextSequence(sequence);
            document.setImportStatus("COMPLETED");
            conversationRepository.save(document);
        } catch (RuntimeException exception) {
            document.setImportStatus("FAILED");
            try { conversationRepository.save(document); } catch (RuntimeException stateFailure) { exception.addSuppressed(stateFailure); }
            try {
                messageRepository.deleteByConversationId(id);
                conversationRepository.delete(document);
            } catch (RuntimeException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
        return new Conversation(id, currentUser.getId());
    }

    // Retrieve conversation only if user owns it
    public Conversation getConversation(
            String conversationId,
            Authentication authentication
    ) {

        User currentUser = currentUserService.getCurrentUser(authentication);

        boolean exists = conversationRepository
                .existsByIdAndOwnerId(conversationId, currentUser.getId());

        if (!exists) {
            return null;
        }

        return new Conversation(conversationId, currentUser.getId());
    }

    // Retrieve only authenticated user's conversations
    public List<ConversationSummary> getAllConversations(
            Authentication authentication
    ) {

        User currentUser = currentUserService.getCurrentUser(authentication);

        return conversationRepository.findAllByOwnerId(currentUser.getId())
                .stream()
                .filter(document -> !document.isImported() || "COMPLETED".equals(document.getImportStatus()))
                .map(document -> new ConversationSummary(
                        document.getId(),
                        document.getTitle(),
                        document.getCreatedAt(),
                        document.getUpdatedAt(),
                        messageRepository.countByConversationId(
                                document.getId()
                        )
                ))
                .sorted((a, b) ->
                        b.getUpdatedAt().compareTo(a.getUpdatedAt()))
                .toList();
    }

    // Retrieve messages only if user owns conversation
    public List<Message> getMessages(
            String conversationId,
            Authentication authentication
    ) {

        Conversation conversation =
                getConversation(conversationId, authentication);

        if (conversation == null) {
            return null;
        }

        return conversation.getMessages();
    }

    // Delete only authenticated user's conversation
    public boolean deleteConversation(
            String conversationId,
            Authentication authentication
    ) {

        User currentUser = currentUserService.getCurrentUser(authentication);

        ConversationDocument document = conversationRepository
                .findByIdAndOwnerId(conversationId, currentUser.getId())
                .orElse(null);

        if (document == null) {
            return false;
        }

        messageRepository.deleteByConversationId(conversationId);
        conversationRepository.delete(document);

        return true;
    }

    // ==========================================
    // AI CONVERSATION TITLE MANAGEMENT
    // ==========================================

    public boolean markTitlePendingIfEligible(
            String conversationId,
            String ownerId
    ) {

        ConversationDocument document = conversationRepository
                .findByIdAndOwnerId(conversationId, ownerId)
                .orElse(null);

        if (document == null) {
            return false;
        }

        String status = document.getTitleStatus();
        String source = document.getTitleSource();

        if (document.isImported() || "USER".equalsIgnoreCase(source) || "IMPORT".equalsIgnoreCase(source)) {
            return false;
        }

        if (document.getTitle() != null
                && !document.getTitle().isBlank()) {
            return false;
        }

        if (status != null
                && !"NOT_STARTED".equalsIgnoreCase(status)) {
            return false;
        }

        document.setTitleStatus("PENDING");
        document.setUpdatedAt(Instant.now());

        conversationRepository.save(document);

        return true;
    }

    public void saveGeneratedTitle(
            String conversationId,
            String ownerId,
            String title
    ) {

        ConversationDocument document = conversationRepository
                .findByIdAndOwnerId(conversationId, ownerId)
                .orElse(null);

        if (document == null) {
            return;
        }

        if (document.isImported() || "USER".equalsIgnoreCase(document.getTitleSource())
                || "IMPORT".equalsIgnoreCase(document.getTitleSource())) {
            return;
        }

        document.setTitle(title);
        document.setTitleSource("AI");
        document.setTitleStatus("GENERATED");
        document.setUpdatedAt(Instant.now());

        conversationRepository.save(document);
    }

    public void markTitleGenerationFailed(
            String conversationId,
            String ownerId
    ) {

        ConversationDocument document = conversationRepository
                .findByIdAndOwnerId(conversationId, ownerId)
                .orElse(null);

        if (document == null
                || document.isImported() || "USER".equalsIgnoreCase(document.getTitleSource())
                || "IMPORT".equalsIgnoreCase(document.getTitleSource())) {
            return;
        }

        document.setTitleStatus("FAILED");
        document.setUpdatedAt(Instant.now());

        conversationRepository.save(document);
    }

    public void saveGeneratedTitle(
            String conversationId,
            String title
    ) {

        ConversationDocument document = conversationRepository
                .findById(conversationId)
                .orElse(null);

        if (document == null) {
            return;
        }

        // Protect against overwriting a user's manual title.
        if (document.isImported() || "USER".equalsIgnoreCase(document.getTitleSource())
                || "IMPORT".equalsIgnoreCase(document.getTitleSource())) {
            return;
        }

        document.setTitle(title);
        document.setTitleSource("AI");
        document.setTitleStatus("GENERATED");
        document.setUpdatedAt(Instant.now());

        conversationRepository.save(document);
    }

    public void markTitleGenerationFailed(String conversationId) {

        ConversationDocument document = conversationRepository
                .findById(conversationId)
                .orElse(null);

        if (document == null
                || document.isImported() || "USER".equalsIgnoreCase(document.getTitleSource())
                || "IMPORT".equalsIgnoreCase(document.getTitleSource())) {
            return;
        }

        document.setTitleStatus("FAILED");
        document.setUpdatedAt(Instant.now());

        conversationRepository.save(document);
    }

    // ==========================================
    // CONVERSATION INNER CLASS
    // ==========================================

    public final class Conversation {

        private final String id;
        private final String ownerId;


        private Conversation(String id, String ownerId) {
            this.id = id;
            this.ownerId = ownerId;
        }

        public String getOwnerId() {
            return ownerId;
        }

        public String getId() {
            return id;
        }

       public synchronized void addMessage(Message message){
            addMessage(message, message.getAttachmentIds());
       }

       public synchronized void addMessage(
               Message message,
               List<String> attachmentIds
       ){
            ConversationDocument document = getDocument();
            long sequence = document.getNextSequence();

            StoredMessage storedMessage = new StoredMessage(
                    UUID.randomUUID().toString(),
                    id,
                    sequence,
                    message.getRole(),
                    message.getContent(),
                    attachmentIds
            );

            messageRepository.save(storedMessage);

            document.setNextSequence(sequence + 1);
            document.setUpdatedAt(Instant.now());

            conversationRepository.save(document);
       }

        public synchronized String getSummary() {
            return getDocument().getSummary();
        }

        public synchronized String getTitle() {
            return getDocument().getTitle();
        }

        public synchronized List<Message> getMessages() {

            return messageRepository
                    .findByConversationIdOrderBySequenceAsc(id)
                    .stream()
                    .map(stored -> new Message(
                            stored.getRole(),
                            stored.getContent(),
                            stored.getAttachmentIds()
                    ))
                    .toList();
        }

        public synchronized List<Message> getMessagesWithSummary() {

            ConversationDocument document = getDocument();

            List<Message> context = new ArrayList<>();

            String summary = document.getSummary();

            if (summary != null && !summary.isBlank()) {
                context.add(new Message(
                        "system",
                        "Conversation summary:\n" + summary
                ));
            }

            List<StoredMessage> recentMessages = messageRepository
                    .findByConversationIdOrderBySequenceAsc(id)
                    .stream()
                    .filter(message ->
                            message.getSequence()
                                    > document.getCompactedThroughSequence()
                    )
                    .toList();

            for (StoredMessage stored : recentMessages) {
                context.add(new Message(
                        stored.getRole(),
                        stored.getContent(),
                        stored.getAttachmentIds()
                ));
            }

            return List.copyOf(context);
        }

        public synchronized void replaceWithCompactedContext(
                String newSummary,
                long compactedThroughSequence
        ) {

            ConversationDocument document = getDocument();

            if (compactedThroughSequence
                    < document.getCompactedThroughSequence()) {
                throw new IllegalArgumentException(
                        "Compaction boundary cannot move backwards"
                );
            }

            document.setSummary(newSummary);
            document.setCompactedThroughSequence(
                    compactedThroughSequence
            );
            document.setUpdatedAt(Instant.now());

            conversationRepository.save(document);
        }

        public synchronized void removeLastMessage(Message message) {

            List<StoredMessage> storedMessages = messageRepository
                    .findByConversationIdOrderBySequenceAsc(id);

            if (storedMessages.isEmpty()) {
                return;
            }

            StoredMessage last =
                    storedMessages.get(storedMessages.size() - 1);

            if (last.getRole().equals(message.getRole())
                    && last.getContent().equals(message.getContent())) {
                messageRepository.delete(last);
            }
        }

        public synchronized List<StoredMessage>
        getUncompactedStoredMessages() {

            ConversationDocument document = getDocument();

            return messageRepository
                    .findByConversationIdOrderBySequenceAsc(id)
                    .stream()
                    .filter(message ->
                            message.getSequence()
                                    > document.getCompactedThroughSequence()
                    )
                    .toList();
        }

        public synchronized CompactionState snapshotCompactionState() {

            ConversationDocument document = getDocument();

            return new CompactionState(
                    document.getSummary(),
                    document.getTitle(),
                    document.getCompactedThroughSequence(),
                    document.getUpdatedAt()
            );
        }

        public synchronized void restoreCompactionState(
                CompactionState state
        ) {

            if (state == null) {
                throw new IllegalArgumentException(
                        "Compaction state cannot be null"
                );
            }

            ConversationDocument document = getDocument();

            document.setSummary(state.summary());
            document.setTitle(state.title());
            document.setCompactedThroughSequence(
                    state.compactedThroughSequence()
            );
            document.setUpdatedAt(state.updatedAt());

            conversationRepository.save(document);
        }

        private ConversationDocument getDocument() {

            return conversationRepository
                    .findByIdAndOwnerId(id, ownerId)
                    .orElseThrow(() ->
                            new IllegalStateException(
                                    "Conversation not found: " + id
                            )
                    );
        }
    }

    // ==========================================
    // COMPACTION STATE RECORD
    // ==========================================

    public record CompactionState(
            String summary,
            String title,
            long compactedThroughSequence,
            Instant updatedAt
    ) {}
}
