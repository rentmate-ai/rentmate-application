package com.rentmate.listing;

import com.rentmate.common.exception.BadRequestException;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Service
public class S3MediaService {

    private static final Logger log = LoggerFactory.getLogger(S3MediaService.class);
    private static final long MAX_BYTES = 10_485_760L;
    private static final Map<String, String> ALLOWED_EXTENSIONS =
            Map.of(
                    "image/jpeg", "jpg",
                    "image/png", "png",
                    "image/webp", "webp");

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final String bucket;
    private final String publicBaseUrl;

    public S3MediaService(
            @Value("${rentmate.s3.endpoint:http://localhost:9010}") String endpoint,
            @Value("${rentmate.s3.presign-endpoint:${rentmate.s3.endpoint:http://localhost:9010}}")
                    String presignEndpoint,
            @Value("${rentmate.s3.region:ap-south-1}") String region,
            @Value("${rentmate.s3.bucket:rentmate-media}") String bucket,
            @Value("${rentmate.s3.access-key:minioadmin}") String accessKey,
            @Value("${rentmate.s3.secret-key:minioadmin}") String secretKey,
            @Value("${rentmate.s3.public-base-url:http://localhost:9010/rentmate-media}")
                    String publicBaseUrl) {
        this.bucket = bucket;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/$", "");
        StaticCredentialsProvider credentials =
                StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
        URI endpointUri = URI.create(endpoint);
        URI presignUri =
                URI.create(
                        presignEndpoint != null && !presignEndpoint.isBlank()
                                ? presignEndpoint
                                : endpoint);
        S3Configuration s3Config =
                S3Configuration.builder().pathStyleAccessEnabled(true).build();

        this.s3Client =
                S3Client.builder()
                        .endpointOverride(endpointUri)
                        .region(Region.of(region))
                        .credentialsProvider(credentials)
                        .serviceConfiguration(s3Config)
                        .build();

        this.s3Presigner =
                S3Presigner.builder()
                        .endpointOverride(presignUri)
                        .region(Region.of(region))
                        .credentialsProvider(credentials)
                        .serviceConfiguration(s3Config)
                        .build();
    }

    private void validateImageMeta(String contentType, long fileSizeBytes) {
        if (!ALLOWED_EXTENSIONS.containsKey(contentType)) {
            throw new BadRequestException(
                    "UNSUPPORTED_MEDIA_TYPE", "Only JPEG, PNG, and WebP images are allowed.");
        }
        if (fileSizeBytes <= 0 || fileSizeBytes > MAX_BYTES) {
            throw new BadRequestException(
                    "INVALID_FILE_SIZE", "Image size must be between 1 byte and 10 MB.");
        }
    }

    private void ensureBucketExists() {
        try {
            s3Client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
        } catch (Exception ex) {
            try {
                s3Client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            } catch (Exception createEx) {
                log.debug("Bucket check/create failed for {}: {}", bucket, createEx.getMessage());
            }
        }
    }

    public PresignedUpload presignListingImage(String listingId, String contentType, long fileSizeBytes) {
        validateImageMeta(contentType, fileSizeBytes);
        ensureBucketExists();
        String ext = ALLOWED_EXTENSIONS.get(contentType);

        String imageId = UUID.randomUUID().toString();
        String objectKey = "listings/" + listingId + "/" + imageId + "." + ext;

        PutObjectRequest putRequest =
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(objectKey)
                        .contentType(contentType)
                        .build();

        PresignedPutObjectRequest presigned =
                s3Presigner.presignPutObject(
                        PutObjectPresignRequest.builder()
                                .signatureDuration(Duration.ofMinutes(10))
                                .putObjectRequest(putRequest)
                                .build());

        return new PresignedUpload(
                imageId, objectKey, presigned.url().toString(), publicUrl(objectKey), 600);
    }

    public UploadedObject putListingImage(String listingId, String contentType, byte[] bytes) {
        long size = bytes != null ? bytes.length : 0L;
        validateImageMeta(contentType, size);
        ensureBucketExists();
        String ext = ALLOWED_EXTENSIONS.get(contentType);
        String imageId = UUID.randomUUID().toString();
        String objectKey = "listings/" + listingId + "/" + imageId + "." + ext;

        PutObjectRequest putRequest =
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(objectKey)
                        .contentType(contentType)
                        .contentLength(size)
                        .build();
        s3Client.putObject(putRequest, RequestBody.fromBytes(bytes));
        return new UploadedObject(imageId, objectKey, publicUrl(objectKey));
    }

    public void verifyUploadedObject(String objectKey, String expectedPrefix) {
        if (!objectKey.startsWith(expectedPrefix)) {
            throw new BadRequestException("INVALID_OBJECT_KEY", "Object key does not belong to listing.");
        }
        try {
            HeadObjectResponse head =
                    s3Client.headObject(HeadObjectRequest.builder().bucket(bucket).key(objectKey).build());
            if (head.contentLength() != null && head.contentLength() > MAX_BYTES) {
                throw new BadRequestException("FILE_TOO_LARGE", "Uploaded object exceeds 10 MB limit.");
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Failed to verify object in bucket={} key={}: {}", bucket, objectKey, ex.getMessage());
            throw new BadRequestException(
                    "UPLOAD_NOT_FOUND", "Uploaded image could not be verified in object storage.");
        }
    }

    public void deleteObjectQuietly(String objectKey) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(objectKey).build());
        } catch (Exception ex) {
            log.warn("Failed to delete S3 object key={}: {}", objectKey, ex.getMessage());
        }
    }

    public String publicUrl(String objectKey) {
        return publicBaseUrl + "/" + objectKey;
    }

    @PreDestroy
    public void shutdown() {
        s3Presigner.close();
        s3Client.close();
    }

    public record PresignedUpload(
            String imageId,
            String objectKey,
            String uploadUrl,
            String publicUrl,
            long expiresInSeconds) {}

    public record UploadedObject(String imageId, String objectKey, String publicUrl) {}
}
