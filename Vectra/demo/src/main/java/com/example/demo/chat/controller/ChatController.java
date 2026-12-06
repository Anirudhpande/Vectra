
package com.example.demo.chat.controller;

import com.example.demo.attachments.service.AttachmentService;
import com.example.demo.chat.model.ConversationSummary;
import com.example.demo.chat.model.Message;
import com.example.demo.chat.service.ChatService;
import com.example.demo.chat.service.CompactionService;
import com.example.demo.chat.service.ContextLimitExceededException;
import com.example.demo.chat.service.ContextManager;
import com.example.demo.chat.service.ConversationStore;
import com.example.demo.chat.service.ConversationTitleService;
import com.example.demo.chat.service.ModelRegistry;
import com.example.demo.chat.service.Modelnfo;
import com.example.demo.credentials.model.API;
import com.example.demo.chat.dto.ChatRequest;
import com.example.demo.chat.dto.ChatResponse;
import com.example.demo.credentials.service.KeyService;
import com.example.demo.providers.core.Provider;
import com.example.demo.providers.core.ProviderRegistry;
import com.example.demo.providers.core.ProviderResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import com.example.demo.attachments.service.AttachmentResolver;
import com.example.demo.attachments.service.DocumentExtractionService;

@RestController
public class ChatController {

    private static final Logger log =
            LoggerFactory.getLogger(ChatController.class);

    private final ConversationStore conversationStore;
    private final ContextManager contextManager;
    private final CompactionService compactionService;
    private final KeyService keyService;
    private final ConversationTitleService conversationTitleService;
    private final AttachmentService attachmentService;
    private final AttachmentResolver attachmentResolver;
    private final DocumentExtractionService documentExtractionService;

    public ChatController(
            ConversationStore conversationStore,
            ContextManager contextManager,
            CompactionService compactionService,
            KeyService keyService,
            ConversationTitleService conversationTitleService,
            AttachmentService attachmentService,
            AttachmentResolver attachmentResolver,
            DocumentExtractionService documentExtractionService
    ) {
        this.conversationStore = conversationStore;
        this.contextManager = contextManager;
        this.compactionService = compactionService;
        this.keyService = keyService;
        this.conversationTitleService = conversationTitleService;
        this.attachmentService = attachmentService;
        this.attachmentResolver = attachmentResolver;
        this.documentExtractionService = documentExtractionService;
    }

    @PostMapping("/api/chats")
    public ChatResponse sendMessage(
            @RequestBody ChatRequest request,
            Authentication authentication
    ) {

        if (request == null
                || isBlank(request.getCredentialId())
                || isBlank(request.getModelId())
                || (isBlank(request.getMessage())
                && (request.getAttachmentIds() == null
                || request.getAttachmentIds().isEmpty()))) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "credentialId, modelId, and message are required"
            );
        }

        API api = keyService.exists(
                request.getCredentialId(),
                authentication
        );




        if (api == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Credential not found"
            );
        }

        Provider provider;

        try {
            provider = ProviderRegistry.getProvider(
                    api.getProviderName()
            );
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported provider for credential"
            );
        }

        Modelnfo model;

        try {
            model = provider.getModelInfo(
                    api,
                    request.getModelId()
            );
        } catch (Exception exception) {
            log.error(
                    "Failed to retrieve model metadata for modelId={}",
                    request.getModelId(),
                    exception
            );

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Model metadata is unavailable"
            );
        }

        log.info(
                "Model metadata: provider={}, model={}, contextLimit={}, outputLimit={}",
                model.getProvider(),
                model.getModelId(),
                model.getMaxContextTokens(),
                model.getMaxOutputTokens()
        );

        log.warn("========== MODEL METADATA CHECK ==========");
        log.warn("Provider: {}", model.getProvider());
        log.warn("Model: {}", model.getModelId());
        log.warn("Context limit: {}", model.getMaxContextTokens());
        log.warn("Output limit: {}", model.getMaxOutputTokens());
        log.warn("===========================================");

        ConversationStore.Conversation conversation =
                findConversation(
                        request.getConversationId(),
                        authentication
                );

        List<String> attachementIds = request.getAttachmentIds();

        try{
            attachmentService.validAttachments(attachementIds, conversation.getOwnerId());
        } catch (RuntimeException exception){
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "One or more attachments are invalid"
            );
        }

        ChatService chatService = new ChatService(
                provider,
                api,
                request.getMessage(),
                contextManager,
                compactionService,
                attachmentResolver,
                documentExtractionService
        );

        ChatResponse chatResponse;

        synchronized (conversation) {

            ConversationStore.CompactionState previousState =
                    conversation.snapshotCompactionState();

            Message userMessage = new Message(
                    "user",
                    request.getMessage(),
                    attachementIds
            );

            conversation.addMessage(userMessage);

            try {
                ProviderResponse providerResponse =
                        chatService.sendMessage(model, conversation);

                if (providerResponse == null) {
                    throw new IllegalStateException(
                            "Provider returned no response"
                    );
                }

                conversation.addMessage(
                        new Message(
                                "assistant",
                                providerResponse.getContent()
                        )
                );

                chatResponse = new ChatResponse(
                        conversation.getId(),
                        conversation.getTitle(),
                        providerResponse
                );

            } catch (ContextLimitExceededException exception) {

                rollbackFailedRequest(
                        conversation,
                        userMessage,
                        previousState
                );

                log.warn(
                        "Context limit exceeded for conversationId={}",
                        conversation.getId(),
                        exception
                );

                throw new ResponseStatusException(
                        HttpStatus.CONTENT_TOO_LARGE,
                        "Conversation exceeds the model context limit"
                );

            } catch (Exception exception) {

                rollbackFailedRequest(
                        conversation,
                        userMessage,
                        previousState
                );

                log.error(
                        "Provider request failed for modelId={}, conversationId={}",
                        request.getModelId(),
                        conversation.getId(),
                        exception
                );

                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Provider request failed"
                );
            }
        }

        // We are now outside the synchronized block.
        // Title generation cannot block the normal chat flow.

        boolean shouldGenerateTitle =
                conversationStore.markTitlePendingIfEligible(
                        conversation.getId(),
                        conversation.getOwnerId()
                );

        if (shouldGenerateTitle) {
            conversationTitleService.generateTitle(
                    api,
                    provider,
                    request.getModelId(),
                    conversation.getId(),
                    conversation.getOwnerId(),
                    request.getMessage(),
                    chatResponse.getResponse()
            );
        }

        return chatResponse;
    }

    private void rollbackFailedRequest(
            ConversationStore.Conversation conversation,
            Message userMessage,
            ConversationStore.CompactionState previousState
    ) {
        conversation.restoreCompactionState(previousState);
        conversation.removeLastMessage(userMessage);
    }

    private ConversationStore.Conversation findConversation(
            String conversationId,
            Authentication authentication
    ) {

        if (isBlank(conversationId)) {
            return conversationStore.createConversation(authentication);
        }

        ConversationStore.Conversation conversation =
                conversationStore.getConversation(
                        conversationId,
                        authentication
                );

        if (conversation == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Conversation not found"
            );
        }

        return conversation;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @GetMapping("/api/chats")
    public List<ConversationSummary> getConversations(
            Authentication authentication
    ) {
        return conversationStore.getAllConversations(authentication);
    }

    @GetMapping("/api/chats/{conversationId}/messages")
    public List<Message> getMessages(
            @PathVariable String conversationId,
            Authentication authentication
    ) {

        List<Message> messages =
                conversationStore.getMessages(
                        conversationId,
                        authentication
                );

        if (messages == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Conversation not found"
            );
        }

        return messages;
    }

    @DeleteMapping("/api/chats/{conversationId}")
    public void deleteConversation(
            @PathVariable String conversationId,
            Authentication authentication
    ) {

        boolean deleted =
                conversationStore.deleteConversation(
                        conversationId,
                        authentication
                );

        if (!deleted) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Conversation not found"
            );
        }
    }
}
