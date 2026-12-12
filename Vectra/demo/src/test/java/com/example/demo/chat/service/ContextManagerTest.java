package com.example.demo.chat.service;

import com.example.demo.chat.model.ContextBudget;
import com.example.demo.chat.model.Message;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextManagerTest {
    @Test
    void reservesOutputAndReportsCompactionThreshold() throws Exception {
        TokenEstimator estimator = new TokenEstimator() {
            @Override public long estimate(String model, List<Message> messages) { return 2400L; }
            @Override public long estimate(String model, List<Message> messages, long additional) { return 2400L; }
        };
        ContextManager manager = new ContextManager(estimator);
        ContextBudget budget = manager.calculateBudget(
                new Modelnfo("TEST", "model", 4096, 1024),
                List.of(new Message("user", "hello")));

        assertEquals(1024, budget.getReservedOutputTokens());
        assertEquals(3072, budget.getAvailableInputTokens());
        assertEquals(2400, budget.getEstimatedInputTokens());
        assertTrue(budget.shouldCompact());
    }
}
