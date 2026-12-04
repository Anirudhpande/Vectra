package com.example.demo.attachments.model;

public record ResolvedAttachment (
    String id,
    String originalFilename,
    String contentType,
    byte[] data){

    public ResolvedAttachment {
        if (data == null || data.length == 0){
            throw new IllegalArgumentException("Attachment data is empty");
        }

        data = data.clone();
    }

    @Override
    public byte[] data(){
        return data.clone();
    }

}
