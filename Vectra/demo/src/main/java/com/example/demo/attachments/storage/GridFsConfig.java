
package com.example.demo.attachments.storage;

import com.mongodb.client.MongoClient;
import com.mongodb.client.gridfs.GridFSBucket;
import com.mongodb.client.gridfs.GridFSBuckets;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
@Configuration
public class GridFsConfig {

    @Bean
    public GridFSBucket gridFSBucket(
            MongoDatabaseFactory databaseFactory
    ) {
        return GridFSBuckets.create(
                databaseFactory.getMongoDatabase(),
                "vectraAttachments"
        );
    }
}
