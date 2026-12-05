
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

        int maxImages = provider.getMaxImagesPerRequest(
                model.getModelId()
        );

        List<ProviderMessage> providerMessages =
                convertToProviderMessages(
                        context,
                        conversation.getOwnerId(),
                        maxImages
                );

        return provider.sendMultimodalRequest(
                api,
                model.getModelId(),
                providerMessages
        );


    }

    private List<ProviderMessage> convertToProviderMessages(
            List<Message> messages,
            String userId,
            int maxImages
    ) throws Exception {

        if (maxImages < 0) {
            throw new IllegalArgumentException(
                    "Maximum image count cannot be negative"
            );
        }

        List<List<String>> selectedAttachments =
                selectRecentAttachments(messages, maxImages);

        List<ProviderMessage> result = new ArrayList<>();

        for (int i = 0; i < messages.size(); i++) {

            Message message = messages.get(i);

            List<ProviderMessage.ContentPart> parts =
                    new ArrayList<>();

            // Preserve all conversation text.
            if (message.getContent() != null
                    && !message.getContent().isBlank()) {

                parts.add(new ProviderMessage.TextPart(
                        message.getContent()
                ));
            }

            // Resolve only the selected images.
            List<ResolvedAttachment> attachments =
                    attachmentResolver.resolve(
                            selectedAttachments.get(i),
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


    private List<List<String>> selectRecentAttachments(
            List<Message> messages,
            int maxImages
    ) {

        List<List<String>> selected = new ArrayList<>();

        for (int i = 0; i < messages.size(); i++) {
            selected.add(new ArrayList<>());
        }

        int remaining = maxImages;

        // Traverse backwards so the newest images get priority.
        for (int i = messages.size() - 1;
             i >= 0 && remaining > 0;
             i--) {

            List<String> attachmentIds =
                    messages.get(i).getAttachmentIds();

            if (attachmentIds == null || attachmentIds.isEmpty()) {
                continue;
            }

            for (int j = attachmentIds.size() - 1;
                 j >= 0 && remaining > 0;
                 j--) {

                selected.get(i).add(attachmentIds.get(j));
                remaining--;
            }
        }

        // Restore original attachment order within each message.
        for (List<String> attachmentIds : selected) {
            java.util.Collections.reverse(attachmentIds);
        }

        return selected.stream()
                .map(List::copyOf)
                .toList();
    }
}
