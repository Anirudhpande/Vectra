package com.example.demo.attachments.repository;

import com.example.demo.attachments.model.Attachment;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.mongodb.repository.Aggregation;
import java.util.List;

import java.util.List;
import java.util.Optional;

@Repository
public interface AttachmentRepository extends MongoRepository<Attachment, String> {

    List<Attachment> findAllByUserIdOrderByCreatedAtDesc(String userId);

    Optional<Attachment> findByIdAndUserId(
            String id,
            String userId
    );

    long countByUserId(String userId);

    @Aggregation(pipeline = {
            "{ '$match': { 'userId': ?0 } }",
            "{ '$group': { '_id': null, 'totalBytes': { '$sum': '$size' } } }"
    })
    List<StorageUsage> getStorageUsage(String userId);

    interface StorageUsage {
        long getTotalBytes();
    }


}
