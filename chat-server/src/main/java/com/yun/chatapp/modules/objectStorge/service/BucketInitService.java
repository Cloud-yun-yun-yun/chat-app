package com.yun.chatapp.modules.objectStorge.service;

import com.yun.chatapp.common.config.StorageConfigProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;

@Service
@RequiredArgsConstructor
@Slf4j
public class BucketInitService {

    private final S3Client s3Client;
    private final StorageConfigProperties storageConfig;

    /**
     * 应用启动时校验并自动创建 bucket。
     * 若 MinIO 中不存在配置的 bucket 则创建，随后应用可正常读写；
     * 可通过 minio.storage.autoCreateBucket=false 关闭自动创建。
     */
    @PostConstruct
    public void init() {
        if (!storageConfig.isAutoCreateBucket()) {
            log.info("autoCreateBucket=false，跳过 bucket 自动创建检查");
            return;
        }
        String bucket = storageConfig.getBucket();
        try {
            HeadBucketRequest headRequest = HeadBucketRequest.builder()
                    .bucket(bucket)
                    .build();
            s3Client.headBucket(headRequest);
            log.info("bucket 已存在: {}", bucket);
        } catch (NoSuchBucketException e) {
            try {
                CreateBucketRequest createRequest = CreateBucketRequest.builder()
                        .bucket(bucket)
                        .build();
                s3Client.createBucket(createRequest);
                log.info("bucket 自动创建成功: {}", bucket);
            } catch (S3Exception ex) {
                log.error("bucket 创建失败: {}", ex.getMessage(), ex);
            }
        } catch (S3Exception e) {
            log.warn("检查 bucket 状态失败: {}", e.getMessage());
        }
    }
}