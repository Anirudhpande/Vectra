package com.example.demo.chat.service;

import com.example.demo.chat.model.ConversationDocument;
import com.example.demo.chat.repository.ConversationRepository;
import com.example.demo.chat.repository.StoredMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.Duration;

/** Removes abandoned import records without exposing incomplete conversations. */
@Service
public class ImportRecoveryService {
    private static final Logger log = LoggerFactory.getLogger(ImportRecoveryService.class);
    private final ConversationRepository conversations;
    private final StoredMessageRepository messages;
    private final Duration lease;

    public ImportRecoveryService(ConversationRepository conversations, StoredMessageRepository messages,
                                 @Value("${vectra.import.pending-expiration:PT30M}") Duration lease) {
        if (lease.isNegative() || lease.isZero()) throw new IllegalArgumentException("Import expiration must be positive");
        this.conversations = conversations;
        this.messages = messages;
        this.lease = lease;
    }

    @Scheduled(fixedDelayString = "${vectra.import.recovery-delay-ms:300000}")
    public void recoverAbandonedImports() {
        Instant cutoff = Instant.now().minus(lease);
        for (ConversationDocument document : conversations.findByImportedTrueAndImportStatusAndUpdatedAtBefore("PENDING", cutoff)) {
            try {
                messages.deleteByConversationId(document.getId());
                conversations.delete(document);
            } catch (RuntimeException failure) {
                log.warn("Unable to recover abandoned import conversationId={} exception={}",
                        document.getId(), failure.getClass().getSimpleName());
            }
        }
    }
}
