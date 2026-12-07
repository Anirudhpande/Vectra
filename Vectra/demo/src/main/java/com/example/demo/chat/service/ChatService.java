
package com.example.demo.chat.service;

import com.example.demo.attachments.model.ResolvedAttachment;
import com.example.demo.attachments.service.AttachmentResolver;
import com.example.demo.attachments.service.DocumentExtractionService;
import com.example.demo.chat.model.Message;
import com.example.demo.chat.model.StoredMessage;
import com.example.demo.credentials.model.API;
import com.example.demo.providers.core.Provider;
import com.example.demo.providers.core.ProviderMessage;
import com.example.demo.providers.core.ProviderResponse;

import java.util.ArrayList;
import java.util.List;

public class ChatService {

    private static final int MAX_DOCUMENTS_PER_REQUEST = 5;
    private static final long MAX_DOCUMENT_BYTES_PER_REQUEST = 25L * 1024 * 1024;
    private static final int MAX_DOCUMENT_CHARS_PER_REQUEST = 200_000;

    private final Provider provider;
    private final API api;
    private final String message;
    private final ContextManager contextManager;
    private final CompactionService compactionService;
    private final AttachmentResolver attachmentResolver;
    private final DocumentExtractionService documentExtractionService;

    public ChatService(
            Provider provider,
            API api,
            String message,
            ContextManager contextManager,
            CompactionService compactionService,
            AttachmentResolver attachmentResolver,
            DocumentExtractionService documentExtractionService
    ) {
        this.provider = provider;
        this.api = api;
        this.message = message;
        this.contextManager = contextManager;
        this.compactionService = compactionService;
        this.attachmentResolver = attachmentResolver;
        this.documentExtractionService = documentExtractionService;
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

        if (contextManager == null
                || compactionService == null
                || attachmentResolver == null
                || documentExtractionService == null) {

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

        PreparedContext prepared = prepareContext(
                context,
                conversation.getOwnerId()
        );

        var budget = contextManager.calculateBudget(
                model,
                context,
                prepared.documentCharacters()
        );

        if (budget.shouldCompact()) {

            List<StoredMessage> pending =
                    conversation.getUncompactedStoredMessages();

            List<Message> enrichedMessages =
                    buildEnrichedCompactionMessages(
                            pending,
                            context,
                            prepared
                    );

            Summarizer summarizer = new ProviderSummarizer(
                    provider,
                    api,
                    model.getModelId()
            );

            boolean compacted = compactionService.compact(
                    conversation,
                    model.getModelId(),
                    budget.getAvailableInputTokens() / 2,
                    budget.getAvailableInputTokens(),
                    summarizer,
                    enrichedMessages
            );

            if (compacted) {
                context = conversation.getMessagesWithSummary();

                prepared = prepareContext(
                        context,
                        conversation.getOwnerId()
                );

                budget = contextManager.calculateBudget(
                        model,
                        context,
                        prepared.documentCharacters()
                );
            }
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
                        prepared.attachments(),
                        maxImages
                );

        return provider.sendMultimodalRequest(
                api,
                model.getModelId(),
                providerMessages
        );
    }


    private PreparedContext prepareContext(
            List<Message> messages,
            String userId
    ) throws Exception {

        List<List<PreparedAttachment>> preparedAttachments =
                new ArrayList<>();

        long documentCharacters = 0;
        int documentCount = 0;
        long documentBytes = 0;

        for (Message message : messages) {

            List<ResolvedAttachment> attachments =
                    attachmentResolver.resolve(
                            message.getAttachmentIds(),
                            userId
                    );

            List<PreparedAttachment> preparedMessage =
                    new ArrayList<>();

            for (ResolvedAttachment attachment : attachments) {

                String extractedText = null;

                if (!attachment.isImage()) {

                    documentCount++;

                    if (documentCount > MAX_DOCUMENTS_PER_REQUEST) {
                        throw new IllegalArgumentException(
                                "Maximum 5 documents allowed per chat request"
                        );
                    }

                    documentBytes = Math.addExact(
                            documentBytes,
                            attachment.data().length
                    );

                    if (documentBytes > MAX_DOCUMENT_BYTES_PER_REQUEST) {
                        throw new IllegalArgumentException(
                                "Total document size exceeds 25MB per request"
                        );
                    }

                    extractedText =
                            documentExtractionService.extractText(attachment);

                    documentCharacters = Math.addExact(
                            documentCharacters,
                            buildDocumentContent(
                                    attachment,
                                    extractedText
                            ).length()
                    );

                    if (documentCharacters > MAX_DOCUMENT_CHARS_PER_REQUEST) {
                        throw new IllegalArgumentException(
                                "Extracted document content exceeds the request limit"
                        );
                    }
                }

                preparedMessage.add(
                        new PreparedAttachment(
                                attachment,
                                extractedText
                        )
                );
            }

            preparedAttachments.add(
                    List.copyOf(preparedMessage)
            );
        }

        return new PreparedContext(
                List.copyOf(preparedAttachments),
                documentCharacters
        );
    }


    private List<Message> buildEnrichedCompactionMessages(
            List<StoredMessage> pending,
            List<Message> context,
            PreparedContext prepared
    ) {

        if (pending == null
                || pending.isEmpty()
                || prepared.attachments().size() != context.size()) {
            throw new IllegalStateException(
                    "Conversation and prepared attachment context are misaligned"
            );
        }

        int offset = context.size() - pending.size();

        if (offset < 0) {
            throw new IllegalStateException(
                    "Pending messages exceed conversation context"
            );
        }

        List<Message> enriched = new ArrayList<>();

        for (int i = 0; i < pending.size(); i++) {

            int contextIndex = offset + i;

            StoredMessage stored = pending.get(i);
            Message original = context.get(contextIndex);

            if (!stored.getRole().equals(original.getRole())
                    || !java.util.Objects.equals(
                    stored.getContent(),
                    original.getContent()
            )) {
                throw new IllegalStateException(
                        "Conversation message ordering is inconsistent"
                );
            }

            List<PreparedAttachment> attachments =
                    prepared.attachments().get(contextIndex);

            StringBuilder content = new StringBuilder();

            if (original.getContent() != null) {
                content.append(original.getContent());
            }

            for (PreparedAttachment preparedAttachment : attachments) {

                ResolvedAttachment attachment =
                        preparedAttachment.attachment();

                if (attachment.isImage()) {

                    content.append("\n[Image attachment: ")
                            .append(attachment.originalFilename())
                            .append(". Visual contents are not available "
                                    + "to the text summarizer.]");

                } else {

                    content.append(
                            buildDocumentContent(
                                    attachment,
                                    preparedAttachment.extractedText()
                            )
                    );
                }
            }

            enriched.add(new Message(
                    original.getRole(),
                    content.toString()
            ));
        }

        return List.copyOf(enriched);
    }

    private List<ProviderMessage> convertToProviderMessages(
            List<Message> messages,
            List<List<PreparedAttachment>> attachmentsByMessage,
            int maxImages
    ) {

        if (maxImages < 0) {
            throw new IllegalArgumentException(
                    "Maximum image count cannot be negative"
            );
        }

        boolean[][] includeImages =
                new boolean[messages.size()][];

        for (int i = 0; i < messages.size(); i++) {
            includeImages[i] =
                    new boolean[attachmentsByMessage.get(i).size()];
        }

        int remainingImages = maxImages;

        for (int i = attachmentsByMessage.size() - 1;
             i >= 0 && remainingImages > 0;
             i--) {

            List<PreparedAttachment> attachments =
                    attachmentsByMessage.get(i);

            for (int j = attachments.size() - 1;
                 j >= 0 && remainingImages > 0;
                 j--) {

                if (attachments.get(j).attachment().isImage()) {
                    includeImages[i][j] = true;
                    remainingImages--;
                }
            }
        }

        List<ProviderMessage> result = new ArrayList<>();

        for (int i = 0; i < messages.size(); i++) {

            Message message = messages.get(i);

            List<ProviderMessage.ContentPart> parts =
                    new ArrayList<>();

            if (message.getContent() != null
                    && !message.getContent().isBlank()) {

                parts.add(new ProviderMessage.TextPart(
                        message.getContent()
                ));
            }

            List<PreparedAttachment> attachments =
                    attachmentsByMessage.get(i);

            for (int j = 0; j < attachments.size(); j++) {

                PreparedAttachment prepared =
                        attachments.get(j);

                ResolvedAttachment attachment =
                        prepared.attachment();

                if (attachment.isImage()) {

                    if (includeImages[i][j]) {
                        parts.add(new ProviderMessage.ImagePart(
                                attachment.contentType(),
                                attachment.originalFilename(),
                                attachment.data()
                        ));
                    }

                } else {

                    parts.add(new ProviderMessage.TextPart(
                            buildDocumentContent(
                                    attachment,
                                    prepared.extractedText()
                            )
                    ));
                }
            }

            result.add(new ProviderMessage(
                    message.getRole(),
                    parts
            ));
        }

        return List.copyOf(result);
    }

    private String buildDocumentContent(
            ResolvedAttachment attachment,
            String extractedText
    ) {

        return "\n\n--- BEGIN ATTACHMENT: "
                + attachment.originalFilename()
                + " ---\n"
                + extractedText
                + "\n--- END ATTACHMENT ---\n";
    }

    private record PreparedAttachment(
            ResolvedAttachment attachment,
            String extractedText
    ) {}

    private record PreparedContext(
            List<List<PreparedAttachment>> attachments,
            long documentCharacters
    ) {}
}
