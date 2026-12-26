package com.rentmate.listing;

import static org.assertj.core.api.Assertions.assertThat;

import com.rentmate.listing.S3MediaService.PresignedUpload;
import java.util.Map;
import org.junit.jupiter.api.Test;

class S3MediaServiceTest {

    @Test
    void supportsCloudinaryConfigParsingSigningAndPublicUrls() {
        S3MediaService cloudinaryService =
                new S3MediaService(
                        "http://localhost:9010",
                        "http://localhost:9010",
                        "ap-south-1",
                        "rentmate-media",
                        "minioadmin",
                        "minioadmin",
                        "http://localhost:9010/rentmate-media",
                        "auto",
                        "cloudinary://123456:mysecret@mycloud",
                        "",
                        "",
                        "",
                        "rentmate");

        assertThat(cloudinaryService.isCloudinaryEnabled()).isTrue();
        PresignedUpload presign = cloudinaryService.presignListingImage("list-1", "image/jpeg", 2048);
        assertThat(presign.uploadUrl()).isEqualTo("cloudinary://direct-upload");

        String cloudinaryUrl =
                "https://res.cloudinary.com/mycloud/image/upload/v1735221/rentmate/listings/list-1/img1.jpg";
        assertThat(cloudinaryService.publicUrl(cloudinaryUrl)).isEqualTo(cloudinaryUrl);
        assertThat(S3MediaService.extractCloudinaryPublicId(cloudinaryUrl))
                .isEqualTo("rentmate/listings/list-1/img1");
        assertThat(cloudinaryService.publicUrl("listings/list-1/old.png"))
                .isEqualTo("http://localhost:9010/rentmate-media/listings/list-1/old.png");

        String sig =
                S3MediaService.signCloudinaryParams(
                        Map.of("timestamp", "1315060510", "public_id", "sample_image"), "abcd");
        // Verified against SHA1("public_id=sample_image&timestamp=1315060510abcd")
        assertThat(sig).isEqualTo("b4ad47fb4e25c7bf5f92a20089f9db59bc302313");
        cloudinaryService.shutdown();
    }

    @Test
    void usesS3WhenCloudinaryNotConfigured() {
        S3MediaService s3Service =
                new S3MediaService(
                        "http://localhost:9010",
                        "http://localhost:9010",
                        "ap-south-1",
                        "rentmate-media",
                        "minioadmin",
                        "minioadmin",
                        "http://localhost:9010/rentmate-media",
                        "auto",
                        "",
                        "",
                        "",
                        "",
                        "rentmate");

        assertThat(s3Service.isCloudinaryEnabled()).isFalse();
        assertThat(s3Service.publicUrl("listings/list-1/a.webp"))
                .isEqualTo("http://localhost:9010/rentmate-media/listings/list-1/a.webp");
        s3Service.shutdown();
    }
}
