package com.rentmate.listing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentmate.common.exception.BadRequestException;
import jakarta.annotation.PreDestroy;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
    private static final Pattern CLOUDINARY_PUBLIC_ID_RE =
            Pattern.compile("/upload/(?:v\\d+/)?(.+?)(?:\\.[a-zA-Z0-9]+)?$");
    private static final Map<String, String> ALLOWED_EXTENSIONS =
            Map.of(
                    "image/jpeg", "jpg",
                    "image/png", "png",
                    "image/webp", "webp");

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final String bucket;
    private final String publicBaseUrl;

    private final boolean useCloudinary;
    private final String cloudinaryCloudName;
    private final String cloudinaryApiKey;
    private final String cloudinaryApiSecret;
    private final String cloudinaryFolder;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Autowired
    public S3MediaService(
            @Value("${rentmate.s3.endpoint:http://localhost:9010}") String endpoint,
            @Value("${rentmate.s3.presign-endpoint:${rentmate.s3.endpoint:http://localhost:9010}}")
                    String presignEndpoint,
            @Value("${rentmate.s3.region:ap-south-1}") String region,
            @Value("${rentmate.s3.bucket:rentmate-media}") String bucket,
            @Value("${rentmate.s3.access-key:minioadmin}") String accessKey,
            @Value("${rentmate.s3.secret-key:minioadmin}") String secretKey,
            @Value("${rentmate.s3.public-base-url:http://localhost:9010/rentmate-media}")
                    String publicBaseUrl,
            @Value("${rentmate.media.provider:auto}") String mediaProvider,
            @Value("${rentmate.cloudinary.url:}") String cloudinaryUrl,
            @Value("${rentmate.cloudinary.cloud-name:}") String cloudName,
            @Value("${rentmate.cloudinary.api-key:}") String cloudinaryKey,
            @Value("${rentmate.cloudinary.api-secret:}") String cloudinarySecret,
            @Value("${rentmate.cloudinary.folder:rentmate}") String cloudinaryFolder) {
        this.bucket = bucket;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/$", "");
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        this.objectMapper = new ObjectMapper();

        String resolvedCloud = trimToEmpty(cloudName);
        String resolvedKey = trimToEmpty(cloudinaryKey);
        String resolvedSecret = trimToEmpty(cloudinarySecret);
        if ((resolvedCloud.isEmpty() || resolvedKey.isEmpty() || resolvedSecret.isEmpty())
                && cloudinaryUrl != null
                && !cloudinaryUrl.isBlank()) {
            String[] parsed = parseCloudinaryUrl(cloudinaryUrl.trim());
            if (resolvedCloud.isEmpty()) resolvedCloud = parsed[0];
            if (resolvedKey.isEmpty()) resolvedKey = parsed[1];
            if (resolvedSecret.isEmpty()) resolvedSecret = parsed[2];
        }

        this.cloudinaryCloudName = resolvedCloud;
        this.cloudinaryApiKey = resolvedKey;
        this.cloudinaryApiSecret = resolvedSecret;
        this.cloudinaryFolder =
                cloudinaryFolder == null ? "" : cloudinaryFolder.trim().replaceAll("^/+|/+$", "");

        String provider = mediaProvider == null ? "auto" : mediaProvider.trim().toLowerCase();
        boolean hasCloudinaryCreds =
                !cloudinaryCloudName.isEmpty()
                        && !cloudinaryApiKey.isEmpty()
                        && !cloudinaryApiSecret.isEmpty();
        this.useCloudinary =
                "cloudinary".equals(provider) || ("auto".equals(provider) && hasCloudinaryCreds);
        if ("cloudinary".equals(provider) && !hasCloudinaryCreds) {
            log.warn("MEDIA_STORAGE_PROVIDER=cloudinary is set, but Cloudinary credentials are missing.");
        }
        if (this.useCloudinary) {
            log.info("Media storage active: Cloudinary (cloud={})", this.cloudinaryCloudName);
        } else {
            log.info("Media storage active: S3/MinIO (endpoint={}, bucket={})", endpoint, bucket);
        }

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

    public boolean isCloudinaryEnabled() {
        return useCloudinary;
    }

    private void validateImageMeta(String contentType, long fileSizeBytes) {
        if (contentType == null || !ALLOWED_EXTENSIONS.containsKey(contentType)) {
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
        String ext = ALLOWED_EXTENSIONS.get(contentType);
        String imageId = UUID.randomUUID().toString();
        String objectKey = "listings/" + listingId + "/" + imageId + "." + ext;

        if (useCloudinary) {
            // Frontend uploads multipart image to /listings/{id}/images/upload for signed Cloudinary delivery
            return new PresignedUpload(imageId, objectKey, "cloudinary://direct-upload", "", 600);
        }

        ensureBucketExists();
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

        if (useCloudinary) {
            return uploadToCloudinary(listingId, contentType, bytes);
        }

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
        if (objectKey == null || objectKey.isBlank()) {
            throw new BadRequestException("INVALID_OBJECT_KEY", "Object key is missing.");
        }
        if (objectKey.startsWith("https://res.cloudinary.com/")) {
            return;
        }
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
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        if (objectKey.startsWith("https://res.cloudinary.com/")) {
            deleteFromCloudinaryQuietly(objectKey);
            return;
        }
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(objectKey).build());
        } catch (Exception ex) {
            log.warn("Failed to delete S3 object key={}: {}", objectKey, ex.getMessage());
        }
    }

    public String publicUrl(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return null;
        }
        if (objectKey.startsWith("http://") || objectKey.startsWith("https://")) {
            return objectKey;
        }
        return publicBaseUrl + "/" + objectKey;
    }

    private UploadedObject uploadToCloudinary(String listingId, String contentType, byte[] bytes) {
        if (cloudinaryCloudName.isEmpty() || cloudinaryApiKey.isEmpty() || cloudinaryApiSecret.isEmpty()) {
            throw new BadRequestException(
                    "MEDIA_NOT_CONFIGURED",
                    "Cloudinary credentials are missing. Configure CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, and CLOUDINARY_API_SECRET.");
        }

        String ext = ALLOWED_EXTENSIONS.get(contentType);
        String imageId = UUID.randomUUID().toString();
        String folderPrefix = cloudinaryFolder.isEmpty() ? "" : cloudinaryFolder + "/";
        String publicId = folderPrefix + "listings/" + listingId + "/" + imageId;
        String timestamp = String.valueOf(Instant.now().getEpochSecond());

        TreeMap<String, String> paramsToSign = new TreeMap<>();
        paramsToSign.put("public_id", publicId);
        paramsToSign.put("timestamp", timestamp);
        String signature = signCloudinaryParams(paramsToSign, cloudinaryApiSecret);

        String boundary = "----RentMateBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody =
                buildCloudinaryMultipart(
                        boundary,
                        Map.of(
                                "api_key", cloudinaryApiKey,
                                "timestamp", timestamp,
                                "public_id", publicId,
                                "signature", signature),
                        imageId + "." + ext,
                        contentType,
                        bytes);

        URI uri =
                URI.create(
                        "https://api.cloudinary.com/v1_1/"
                                + cloudinaryCloudName
                                + "/image/upload");
        HttpRequest req =
                HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(30))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                        .build();

        try {
            HttpResponse<String> resp =
                    httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                log.warn("Cloudinary upload failed status={} body={}", resp.statusCode(), resp.body());
                String message =
                        resp.statusCode() == 401
                                ? "Cloudinary authentication failed. Check CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, and CLOUDINARY_API_SECRET."
                                : "Could not upload image to Cloudinary.";
                throw new BadRequestException("CLOUDINARY_UPLOAD_FAILED", message);
            }
            JsonNode root = objectMapper.readTree(resp.body());
            String secureUrl = root.path("secure_url").asText("");
            if (secureUrl.isBlank()) {
                secureUrl = root.path("url").asText("");
            }
            if (secureUrl.isBlank()) {
                throw new BadRequestException(
                        "CLOUDINARY_UPLOAD_FAILED", "Cloudinary did not return an image URL.");
            }
            return new UploadedObject(imageId, secureUrl, secureUrl);
        } catch (BadRequestException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Cloudinary upload error: {}", ex.getMessage());
            throw new BadRequestException(
                    "CLOUDINARY_UPLOAD_FAILED", "Image upload to Cloudinary failed.");
        }
    }

    private void deleteFromCloudinaryQuietly(String secureUrl) {
        if (cloudinaryCloudName.isEmpty() || cloudinaryApiKey.isEmpty() || cloudinaryApiSecret.isEmpty()) {
            return;
        }
        String publicId = extractCloudinaryPublicId(secureUrl);
        if (publicId == null) {
            return;
        }
        try {
            String timestamp = String.valueOf(Instant.now().getEpochSecond());
            TreeMap<String, String> paramsToSign = new TreeMap<>();
            paramsToSign.put("public_id", publicId);
            paramsToSign.put("timestamp", timestamp);
            String signature = signCloudinaryParams(paramsToSign, cloudinaryApiSecret);

            String boundary = "----RentMateDel" + UUID.randomUUID().toString().replace("-", "");
            byte[] body =
                    buildCloudinaryMultipart(
                            boundary,
                            Map.of(
                                    "api_key", cloudinaryApiKey,
                                    "timestamp", timestamp,
                                    "public_id", publicId,
                                    "signature", signature),
                            null,
                            null,
                            null);
            URI uri =
                    URI.create(
                            "https://api.cloudinary.com/v1_1/"
                                    + cloudinaryCloudName
                                    + "/image/destroy");
            HttpRequest req =
                    HttpRequest.newBuilder(uri)
                            .timeout(Duration.ofSeconds(15))
                            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                            .build();
            httpClient.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ex) {
            log.warn("Failed to delete Cloudinary asset url={}: {}", secureUrl, ex.getMessage());
        }
    }

    static String signCloudinaryParams(Map<String, String> sortedParams, String apiSecret) {
        TreeMap<String, String> ordered = new TreeMap<>(sortedParams);
        String payload =
                ordered.entrySet().stream()
                        .filter(e -> e.getValue() != null && !e.getValue().isEmpty())
                        .map(e -> e.getKey() + "=" + e.getValue())
                        .collect(Collectors.joining("&"))
                        + apiSecret;
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-1 not available", ex);
        }
    }

    static String[] parseCloudinaryUrl(String rawUrl) {
        try {
            URI uri = URI.create(rawUrl);
            String userInfo = uri.getUserInfo();
            String cloud = uri.getHost() != null ? uri.getHost() : "";
            if (userInfo == null || !userInfo.contains(":")) {
                return new String[] {cloud, "", ""};
            }
            int idx = userInfo.indexOf(':');
            return new String[] {cloud, userInfo.substring(0, idx), userInfo.substring(idx + 1)};
        } catch (Exception ex) {
            return new String[] {"", "", ""};
        }
    }

    static String extractCloudinaryPublicId(String url) {
        if (url == null) return null;
        Matcher m = CLOUDINARY_PUBLIC_ID_RE.matcher(url);
        return m.find() ? m.group(1) : null;
    }

    private static byte[] buildCloudinaryMultipart(
            String boundary,
            Map<String, String> fields,
            String filename,
            String contentType,
            byte[] fileBytes) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (Map.Entry<String, String> entry : fields.entrySet()) {
                out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(
                        ("Content-Disposition: form-data; name=\"" + entry.getKey() + "\"\r\n\r\n")
                                .getBytes(StandardCharsets.UTF_8));
                out.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            if (fileBytes != null && filename != null && contentType != null) {
                out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(
                        ("Content-Disposition: form-data; name=\"file\"; filename=\""
                                        + filename
                                        + "\"\r\n")
                                .getBytes(StandardCharsets.UTF_8));
                out.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.write(fileBytes);
                out.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to build multipart body", ex);
        }
    }

    private static String trimToEmpty(String s) {
        return s == null ? "" : s.trim();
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
