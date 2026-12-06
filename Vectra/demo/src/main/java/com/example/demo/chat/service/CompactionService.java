
package com.example.demo.chat.service;

import com.example.demo.chat.model.Message;
import com.example.demo.chat.model.StoredMessage;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class CompactionService {

    private final TokenEstimator tokenEstimator;

    public CompactionService(TokenEstimator tokenEstimator) {
        this.tokenEstimator = tokenEstimator;
    }

    public boolean compact(
            ConversationStore.Conversation conversation,
            String modelId,
            long targetRecentTokens,
            long availableInputTokens,
            Summarizer summarizer
    ) throws Exception {

        List<StoredMessage> pending =
                conversation.getUncompactedStoredMessages();

        List<Message> messages = pending.stream()
                .map(stored -> new Message(
                        stored.getRole(),
                        stored.getContent()
                ))
                .toList();

        return compact(
                conversation,
                modelId,
                targetRecentTokens,
                availableInputTokens,
                summarizer,
                messages
        );
    }

    public boolean compact(
            ConversationStore.Conversation conversation,
            String modelId,
            long targetRecentTokens,
            long availableInputTokens,
            Summarizer summarizer,
            List<Message> enrichedMessages
    ) throws Exception {

        if (conversation == null
                || modelId == null || modelId.isBlank()
                || summarizer == null
                || enrichedMessages == null) {
            throw new IllegalArgumentException(
                    "Invalid compaction arguments"
            );
        }

        if (targetRecentTokens <= 0 || availableInputTokens <= 0) {
            throw new IllegalArgumentException(
                    "Token budgets must be positive"
            );
        }

        List<StoredMessage> pending =
                conversation.getUncompactedStoredMessages();

        if (pending == null || pending.size() < 2) {
            return false;
        }

        if (enrichedMessages.size() != pending.size()) {
            throw new IllegalArgumentException(
                    "Enriched messages must match uncompacted messages"
            );
        }

        int splitIndex = findSplitIndex(
                enrichedMessages,
                modelId,
                targetRecentTokens
        );

        if (splitIndex <= 0) {
            splitIndex = findSplitIndex(
                    enrichedMessages,
                    modelId,
                    availableInputTokens
            );
        }

        if (splitIndex <= 0) {
            return false;
        }

        List<Message> messagesToCompact =
                new ArrayList<>(
                        enrichedMessages.subList(0, splitIndex)
                );

        List<Message> recentMessages =
                new ArrayList<>(
                        enrichedMessages.subList(
                                splitIndex,
                                enrichedMessages.size()
                        )
                );

        String summary = summarizer.summarize(
                conversation.getSummary(),
                messagesToCompact
        );

        if (summary == null) {
            summary = "";
        }

        summary = fitSummaryToBudget(
                summary,
                recentMessages,
                modelId,
                availableInputTokens
        );

        long compactedThroughSequence =
                pending.get(splitIndex - 1).getSequence();

        conversation.replaceWithCompactedContext(
                summary,
                compactedThroughSequence
        );

        return true;
    }

    private int findSplitIndex(
            List<Message> messages,
            String modelId,
            long targetRecentTokens
    ) throws Exception {

        for (int index = 1; index < messages.size(); index++) {

            List<Message> recent =
                    messages.subList(index, messages.size());

            if (tokenEstimator.estimate(modelId, recent)
                    <= targetRecentTokens) {
                return index;
            }
        }

        return 0;
    }

    private String fitSummaryToBudget(
            String summary,
            List<Message> recentMessages,
            String modelId,
            long availableInputTokens
    ) throws Exception {

        String candidate = summary == null ? "" : summary;

        long recentTokens = tokenEstimator.estimate(
                modelId,
                recentMessages
        );

        if (recentTokens > availableInputTokens) {
            throw new ContextLimitExceededException(
                    "Recent messages exceed the available input budget"
            );
        }

        while (estimateContext(
                modelId,
                candidate,
                recentMessages
        ) > availableInputTokens) {

            if (candidate.isEmpty()) {
                throw new ContextLimitExceededException(
                        "Recent messages exceed the input budget"
                );
            }

            int newLength = Math.max(
                    0,
                    candidate.length() * 3 / 4
            );

            candidate = candidate.substring(0, newLength);
        }

        return candidate;
    }

    private long estimateContext(
            String modelId,
            String summary,
            List<Message> recentMessages
    ) throws Exception {

        List<Message> context = new ArrayList<>();

        if (summary != null && !summary.isBlank()) {
            context.add(new Message(
                    "system",
                    "Conversation summary:\n" + summary
            ));
        }

        context.addAll(recentMessages);

        return tokenEstimator.estimate(modelId, context);
    }
}
