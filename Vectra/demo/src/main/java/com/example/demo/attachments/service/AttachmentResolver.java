package com.example.demo.attachments.service;

import com.example.demo.attachments.model.Attachment;
import com.example.demo.attachments.model.ResolvedAttachment;
import org.apache.tomcat.util.http.fileupload.MultipartStream;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@Service
public class AttachmentResolver {

        private static final int MAX_ATTACHMENTS = 5;
        private static final long MAX_FILE_SIZE = 10*1042*1042;

        private final AttachmentService attachmentService;

        public AttachmentResolver(AttachmentService attachmentService){
            this.attachmentService = attachmentService;
        }

        public List<ResolvedAttachment> resolve(
                List<String> attachmentIds,
                String userId
        ) throws IOException{

            if(attachmentIds == null || attachmentIds.isEmpty()){
                return List.of();
            }

            if(attachmentIds.size() > MAX_ATTACHMENTS){
                throw new IllegalArgumentException("A maximum number of 5 images is allowed per message");
            }

            List<Attachment> attachments = attachmentService.validAttachments(attachmentIds, userId);

            List<ResolvedAttachment> resolved = new ArrayList<>();

            for(Attachment attachment : attachments){
                if(attachment.getContentType() == null || !attachment.getContentType().startsWith("image/")){
                    throw new IllegalArgumentException("Unsupported attachment type");
                }

                if(attachment.getSize() > MAX_FILE_SIZE) {
                    throw new IllegalArgumentException("Attachment exceeds the 10 MB limit");
                }

                try(InputStream input = attachmentService.getAttachmentContent(attachment.getId(), userId)){

                    byte[] data = input.readAllBytes();

                    if(data.length == 0 || data.length > MAX_FILE_SIZE) {
                        throw new IllegalArgumentException("Invalid attachment size");
                    }

                    resolved.add(new ResolvedAttachment(
                            attachment.getId(),
                            attachment.getOriginalFilename(),
                            attachment.getContentType(),
                            data
                    ));
                }
            }

            return List.copyOf(resolved);

        }
}
