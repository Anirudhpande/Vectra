
package com.example.demo.imagegeneration.core;

public record GeneratedImage(
        byte[] data,
        String contentType,
        String filename
) {
    public GeneratedImage {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException(
                    "Generated image data cannot be empty"
            );
        }

        if (contentType == null || contentType.isBlank()) {
            throw new IllegalArgumentException(
                    "Image content type is required"
            );
        }

        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException(
                    "Image filename is required"
            );
        }
    }
}
