
package com.example.demo.attachments.service;

import com.example.demo.attachments.model.Attachment;
import com.example.demo.attachments.model.ResolvedAttachment;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class AttachmentResolver {

    private static final int MAX_ATTACHMENTS = 5;
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    private static final Set<String> SUPPORTED_DOCUMENT_EXTENSIONS = Set.of(
            "pdf", "docx", "xlsx",
            "txt", "md", "csv", "json", "xml", "yaml", "yml",
            "java", "py", "js", "jsx", "ts", "tsx",
            "html", "css", "sql", "c", "cpp", "h", "hpp",
            "cs", "go", "rs", "php", "sh",
            "properties", "log"
    );

    private final AttachmentService attachmentService;

    public AttachmentResolver(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    public List<ResolvedAttachment> resolve(
            List<String> attachmentIds,
            String userId
    ) throws IOException {

        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return List.of();
        }

        if (attachmentIds.size() > MAX_ATTACHMENTS) {
            throw new IllegalArgumentException(
                    "A maximum of 5 attachments is allowed per message"
            );
        }

        List<Attachment> attachments =
                attachmentService.validAttachments(attachmentIds, userId);

        List<ResolvedAttachment> resolved = new ArrayList<>();

        for (Attachment attachment : attachments) {

            if (attachment.getSize() > MAX_FILE_SIZE) {
                throw new IllegalArgumentException(
                        "Attachment exceeds the 10 MB limit"
                );
            }

            String contentType = attachment.getContentType();
            String filename = attachment.getOriginalFilename();

            boolean isImage = contentType != null
                    && contentType.toLowerCase(Locale.ROOT).startsWith("image/");

            boolean isSupportedDocument =
                    isSupportedDocument(filename);

            if (!isImage && !isSupportedDocument) {
                throw new IllegalArgumentException(
                        "Unsupported attachment type: " + filename
                );
            }

            try (InputStream input =
                         attachmentService.getAttachmentContent(
                                 attachment.getId(), userId
                         )) {

                byte[] data = input.readAllBytes();

                if (data.length == 0 || data.length > MAX_FILE_SIZE) {
                    throw new IllegalArgumentException(
                            "Invalid attachment size"
                    );
                }

                resolved.add(new ResolvedAttachment(
                        attachment.getId(),
                        filename,
                        contentType,
                        data
                ));
            }
        }

        return List.copyOf(resolved);
    }

    private boolean isSupportedDocument(String filename) {

        if (filename == null || !filename.contains(".")) {
            return false;
        }

        String extension = filename.substring(
                filename.lastIndexOf('.') + 1
        ).toLowerCase(Locale.ROOT);

        return SUPPORTED_DOCUMENT_EXTENSIONS.contains(extension);
    }
}
