
package com.example.demo.attachments.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "user_storage_quotas")
public class UserStorageQuota {

    @Id
    private String userId;

    private long usedBytes;
    private long fileCount;

    public UserStorageQuota() {
    }

    public UserStorageQuota(
            String userId,
            long usedBytes,
            long fileCount
    ) {
        this.userId = userId;
        this.usedBytes = usedBytes;
        this.fileCount = fileCount;
    }

    public String getUserId() {
        return userId;
    }

    public long getUsedBytes() {
        return usedBytes;
    }

    public long getFileCount() {
        return fileCount;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public void setUsedBytes(long usedBytes) {
        this.usedBytes = usedBytes;
    }

    public void setFileCount(long fileCount) {
        this.fileCount = fileCount;
    }
}
