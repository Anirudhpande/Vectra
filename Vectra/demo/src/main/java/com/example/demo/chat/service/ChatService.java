
package com.example.demo.chat.service;

import com.example.demo.attachments.model.ResolvedAttachment;
import com.example.demo.attachments.service.AttachmentResolver;
import com.example.demo.credentials.model.API;
import com.example.demo.chat.model.Message;
import com.example.demo.providers.core.Provider;
import com.example.demo.providers.core.ProviderMessage;
import com.example.demo.providers.core.ProviderResponse;

import java.util.ArrayList;
import java.util.List;

public class ChatService {

    private final Provider provider;
    private final API api;
    private final String message;
    private final ContextManager contextManager;
    private final CompactionService compactionService;
    private final AttachmentResolver attachmentResolver;

    public ChatService(
            Provider provider,
            API api,
            String message,
            ContextManager contextManager,
            CompactionService compactionService,
            AttachmentResolver attachmentResolver
    ) {
        this.provider = provider;
        this.api = api;
        this.message = message;
        this.contextManager = contextManager;
        this.compactionService = compactionService;
        this.attachmentResolver = attachmentResolver;
    }

    public ProviderResponse sendMessage(String selectedModel)
            throws Exception {

        List<Message> messages = new ArrayList<>();
        messages.add(new Message("user", message));

        return provider.sendRequest(api, selectedModel, messages);
    }

    public ProviderResponse sendMessage(
            String selectedModel,
            List<Message> messages
    ) throws Exception {

        return provider.sendRequest(api, selectedModel, messages);
    }

    public ProviderResponse sendMessage(
            Modelnfo model,
            ConversationStore.Conversation conversation
    ) throws Exception {

        if (contextManager == null || compactionService == null
                || attachmentResolver == null) {
            throw new IllegalStateException(
                    "Chat services are not configured"
            );
        }

        if (model == null || conversation == null) {
            throw new IllegalArgumentException(
                    "Model and conversation are required"
            );
        }

        List<Message> context =
                conversation.getMessagesWithSummary();

        var budget = contextManager.calculateBudget(model, context);

        boolean hasImages = context.stream()
                .anyMatch(m -> m.getAttachmentIds() != null
                        && !m.getAttachmentIds().isEmpty());

        // Do not compact image-bearing history with the text-only summarizer.
        if (budget.shouldCompact() && !hasImages) {

            Summarizer summarizer = new ProviderSummarizer(
                    provider,
                    api,
                    model.getModelId()
            );

            compactionService.compact(
                    conversation,
                    model.getModelId(),
                    budget.getAvailableInputTokens() / 2,
                    budget.getAvailableInputTokens(),
                    summarizer
            );

            context = conversation.getMessagesWithSummary();
            budget = contextManager.calculateBudget(model, context);
        }

        if (budget.getEstimatedInputTokens()
                > budget.getAvailableInputTokens()) {

            throw new ContextLimitExceededException(
                    "Conversation exceeds the model input budget. "
                            + "Estimated input tokens: "
                            + budget.getEstimatedInputTokens()
                            + ", available input tokens: "
                            + budget.getAvailableInputTokens()
            );
        }

        List<ProviderMessage> providerMessages =
                convertToProviderMessages(
                        context,
                        conversation.getOwnerId()
                );
        
        return provider.sendMultimodalRequest(
                api,
                model.getModelId(),
                providerMessages
        );


    }

    private List<ProviderMessage> convertToProviderMessages(
            List<Message> messages,
            String userId
    ) throws Exception {

        List<ProviderMessage> result = new ArrayList<>();

        for (Message message : messages) {

            List<ProviderMessage.ContentPart> parts =
                    new ArrayList<>();

            if (message.getContent() != null
                    && !message.getContent().isBlank()) {

                parts.add(new ProviderMessage.TextPart(
                        message.getContent()
                ));
            }

            List<ResolvedAttachment> attachments =
                    attachmentResolver.resolve(
                            message.getAttachmentIds(),
                            userId
                    );

            for (ResolvedAttachment attachment : attachments) {

                parts.add(new ProviderMessage.ImagePart(
                        attachment.contentType(),
                        attachment.originalFilename(),
                        attachment.data()
                ));
            }

            result.add(new ProviderMessage(
                    message.getRole(),
                    parts
            ));
        }

        return List.copyOf(result);
    }
}
