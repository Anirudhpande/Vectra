
package com.example.demo.attachments.repository;

import com.example.demo.attachments.model.UserStorageQuota;
import com.mongodb.client.result.UpdateResult;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class UserStorageQuotaRepository {

    private final MongoTemplate mongoTemplate;

    public UserStorageQuotaRepository(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public boolean reserve(
            String userId,
            long incomingBytes,
            long maxStorage,
            long maxFiles
    ) {
        if (incomingBytes <= 0 || incomingBytes > maxStorage) {
            return false;
        }

        // Initialize the user's quota document if it doesn't exist.
        Query initializationQuery = new Query(
                Criteria.where("_id").is(userId)
        );

        Update initializationUpdate = new Update()
                .setOnInsert("usedBytes", 0L)
                .setOnInsert("fileCount", 0L);

        try {
            mongoTemplate.upsert(
                    initializationQuery,
                    initializationUpdate,
                    UserStorageQuota.class
            );
        } catch (DuplicateKeyException ignored) {
            // Another concurrent request created the document.
        }

        // Atomically reserve storage and one file slot.
        Query reservationQuery = new Query(
                Criteria.where("_id").is(userId)
                        .and("usedBytes").lte(maxStorage - incomingBytes)
                        .and("fileCount").lt(maxFiles)
        );

        Update reservationUpdate = new Update()
                .inc("usedBytes", incomingBytes)
                .inc("fileCount", 1);

        UserStorageQuota result = mongoTemplate.findAndModify(
                reservationQuery,
                reservationUpdate,
                FindAndModifyOptions.options().returnNew(true),
                UserStorageQuota.class
        );

        return result != null;
    }

    public void release(String userId, long bytes) {

        Query query = new Query(
                Criteria.where("_id").is(userId)
                        .and("usedBytes").gte(bytes)
                        .and("fileCount").gte(1)
        );

        Update update = new Update()
                .inc("usedBytes", -bytes)
                .inc("fileCount", -1);

        UpdateResult result = mongoTemplate.updateFirst(
                query,
                update,
                UserStorageQuota.class
        );

        if (result.getMatchedCount() == 0) {
            throw new IllegalStateException(
                    "Could not release attachment storage quota"
            );
        }
    }
}
