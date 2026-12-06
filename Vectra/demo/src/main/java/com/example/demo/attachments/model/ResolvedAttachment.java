
package com.example.demo.attachments.model;

public record ResolvedAttachment(
        String id,
        String originalFilename,
        String contentType,
        byte[] data,
        String extractedText
) {

    public ResolvedAttachment {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("Attachment data is empty");
        }

        data = data.clone();
    }

    // Backward compatibility with existing four-argument calls
    public ResolvedAttachment(
            String id,
            String originalFilename,
            String contentType,
            byte[] data
    ) {
        this(id, originalFilename, contentType, data, null);
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    public boolean isImage() {
        return contentType != null
                && contentType.toLowerCase()
                .startsWith("image/");
    }

    public boolean isDocument() {
        return !isImage();
    }

    public boolean hasExtractedText() {
        return extractedText != null && !extractedText.isBlank();
    }
}
