
package com.example.demo.attachments.service;

import com.example.demo.attachments.model.ResolvedAttachment;
import org.apache.tika.Tika;
import org.apache.tika.detect.DefaultDetector;
import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.mime.MediaTypeRegistry;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.parser.pdf.PDFParserConfig;
import org.apache.tika.parser.csv.TextAndCSVParser;
import org.apache.tika.parser.html.JSoupParser;
import org.apache.tika.parser.microsoft.ooxml.OOXMLParser;
import org.apache.tika.parser.pdf.PDFParser;
import org.apache.tika.parser.txt.TXTParser;
import org.apache.tika.parser.xml.XMLParser;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Service;
import org.xml.sax.SAXException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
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

    private final AutoDetectParser parser = createParser();

    private static AutoDetectParser createParser() {
        PDFParser pdfParser = new PDFParser();

        PDFParserConfig pdfConfig = new PDFParserConfig();
        pdfConfig.setExtractInlineImages(false);
        pdfConfig.setExtractInlineImageMetadataOnly(false);
        pdfConfig.setExtractActions(false);
        pdfConfig.setExtractAnnotationText(false);
        pdfConfig.setExtractBookmarksText(false);
        pdfConfig.setExtractAcroFormContent(false);
        pdfConfig.setParseIncrementalUpdates(false);
        pdfConfig.setMaxIncrementalUpdates(0);
        pdfConfig.setOcrStrategy(PDFParserConfig.OCR_STRATEGY.NO_OCR);
        pdfParser.setPDFParserConfig(pdfConfig);

        return new AutoDetectParser(
                new DefaultDetector(),
                pdfParser,
                new OOXMLParser(),
                new JSoupParser(),
                new TXTParser(),
                new TextAndCSVParser(),
                new XMLParser()
        );
    }

    public String extractText(ResolvedAttachment attachment)
            throws IOException, TikaException, SAXException {

        if (attachment == null || attachment.data() == null) {
            throw new IllegalArgumentException("Attachment data is missing");
        }

        byte[] data = attachment.data();

        if (data.length == 0) {
            throw new IllegalArgumentException("Attachment is empty");
        }

        String filename = attachment.originalFilename() == null
                ? "unknown"
                : attachment.originalFilename();

        String detectedType = tika.detect(
                new ByteArrayInputStream(data),
                filename
        );

        if (!isSupportedType(detectedType, filename)) {
            throw new IllegalArgumentException(
                    "Unsupported file type: " + detectedType
            );
        }

        Metadata metadata = new Metadata();
        metadata.set("resourceName", filename);

        BodyContentHandler handler =
                new BodyContentHandler(MAX_EXTRACTED_CHARS);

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

    private boolean isSupportedType(String detectedType, String filename) {

        if (SUPPORTED_TYPES.contains(detectedType)) {
            return true;
        }

        return "text/plain".equals(detectedType) && isTextFile(filename);
    }

    private boolean isTextFile(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);

        return lower.matches(
                ".*\\.(txt|md|csv|json|xml|yaml|yml|java|py|js|jsx|ts|tsx|html|css|sql|c|cpp|h|hpp|cs|go|rs|php|sh|properties|log)$"
        );
    }
}
