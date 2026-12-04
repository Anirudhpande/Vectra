package com.example.demo.providers.core;

import java.util.List;

public record ProviderMessage (
        String role,
        List<ContentPart> content
){

    public ProviderMessage {
        if(role == null || role.isBlank()){
            throw new IllegalArgumentException("Message role is required");
        }

        content = content == null ? List.of() : List.copyOf(content);
    }

    public sealed interface ContentPart permits TextPart, ImagePart {
    }

    public record TextPart(String text) implements ContentPart {
    }

    public record ImagePart(
            String mediaType,
            String filename,
            byte[] data
    ) implements ContentPart {
        public ImagePart {
            if (mediaType == null || !mediaType.startsWith("image/")){
                throw  new IllegalArgumentException("Invalid image media type");
            }

            if( data == null || data.length == 0){
                throw new IllegalArgumentException("Image data is empty");
            }

            data = data.clone();
        }

        @Override
        public byte[] data(){
            return data.clone();
        }
    }
}
