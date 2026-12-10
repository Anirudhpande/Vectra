package com.example.demo.chat.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ShareProviderDetectorTest {
    private final ShareProviderDetector detector = new ShareProviderDetector();

    @Test void detectsSupportedUrls() {
        assertEquals(ShareProviderDetector.Provider.CHATGPT, detector.detect("https://chatgpt.com/share/a12b-34cd"));
        assertEquals(ShareProviderDetector.Provider.CLAUDE, detector.detect("https://claude.ai/share/a12b-34cd"));
        assertEquals(ShareProviderDetector.Provider.GEMINI, detector.detect("https://gemini.google.com/share/example_1"));
        assertEquals(ShareProviderDetector.Provider.GEMINI, detector.detect("https://share.gemini.google/example_1"));
        assertEquals("example_1", detector.shareId(detector.parse("https://gemini.google.com/share/example_1/")));
    }

    @Test void rejectsUnsafeOrUnsupportedUrls() {
        assertThrows(ConversationImportException.class, () -> detector.detect("http://chatgpt.com/share/a12b"));
        assertThrows(ConversationImportException.class, () -> detector.detect("https://chatgpt.com:444/share/a12b"));
        assertThrows(ConversationImportException.class, () -> detector.detect("https://chatgpt.com.evil.test/share/a12b"));
        assertThrows(ConversationImportException.class, () -> detector.detect("https://chatgpt.com/share/not valid"));
    }
}
