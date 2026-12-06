
package com.example.demo.attachments.storage;

import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.model.GridFSUploadOptions;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;

@Component
public class GridFsAttachmentStorage implements AttachmentStorage {

    private final GridFSBucket gridFSBucket;

    public GridFsAttachmentStorage(GridFSBucket gridFSBucket) {
        this.gridFSBucket = gridFSBucket;
    }

    @Override
    public String store(
            InputStream inputStream,
            String userId,
            String filename
    ) throws IOException {

        GridFSUploadOptions options = new GridFSUploadOptions()
                .metadata(
                        new org.bson.Document("userId", userId)
                                .append("filename", filename)
                );

        ObjectId id = gridFSBucket.uploadFromStream(
                filename,
                inputStream,
                options
        );

        return id.toHexString();
    }

    @Override
    public InputStream load(String storageKey) throws IOException {
        try {
            return gridFSBucket.openDownloadStream(
                    new ObjectId(storageKey)
            );
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid attachment storage key", exception);
        }
    }

    @Override
    public void delete(String storageKey) throws IOException {
        try {
            gridFSBucket.delete(new ObjectId(storageKey));
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid attachment storage key", exception);
        }
    }
}
