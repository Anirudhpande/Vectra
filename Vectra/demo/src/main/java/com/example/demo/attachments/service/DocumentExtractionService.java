
package com.example.demo.attachments.service;

import com.example.demo.attachments.model.ResolvedAttachment;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Service;
import org.xml.sax.SAXException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@Service
public class DocumentExtractionService {

    private static final int MAX_EXTRACTED_CHARS = 100_000;

    private static final Set<String> SUPPORTED_TYPES = Set.of(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "text/plain",
            "text/csv",
            "application/json",
            "application/xml",
            "text/xml",
            "text/html"
    );

    private final Tika tika = new Tika();

    public String extractText(ResolvedAttachment attachment)
            throws IOException, TikaException, SAXException {

        if (attachment == null || attachment.data() == null) {
            throw new IllegalArgumentException("Attachment data is missing");
        }

        byte[] data = attachment.data();

        if (data.length == 0) {
            throw new IllegalArgumentException("Attachment is empty");
        }

        String detectedType = tika.detect(
                new ByteArrayInputStream(data),
                attachment.originalFilename()
        );

        String filename = attachment.originalFilename() == null
                ? "unknown"
                : attachment.originalFilename();

        boolean isCodeOrText = isTextFile(filename);

        if (!SUPPORTED_TYPES.contains(detectedType) && !isCodeOrText) {
            throw new IllegalArgumentException(
                    "Unsupported file type: " + detectedType
            );
        }

        Metadata metadata = new Metadata();
        metadata.set("resourceName", filename);

        BodyContentHandler handler =
                new BodyContentHandler(MAX_EXTRACTED_CHARS);

        AutoDetectParser parser = new AutoDetectParser();
        ParseContext context = new ParseContext();

        try (ByteArrayInputStream input =
                     new ByteArrayInputStream(data)) {

            parser.parse(input, handler, metadata, context);
        }

        String extracted = handler.toString().trim();

        if (extracted.isBlank()) {
            return "[No readable text could be extracted from this file.]";
        }

        return extracted;
    }

    private boolean isTextFile(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);

        return lower.matches(
                ".*\\.(txt|md|csv|json|xml|yaml|yml|java|py|js|jsx|ts|tsx|html|css|sql|c|cpp|h|hpp|cs|go|rs|php|sh|properties|log)$"
        );
    }
}
