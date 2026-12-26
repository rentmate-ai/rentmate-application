package com.rentmate.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** AES-256-GCM encryption for private fields such as full residential street addresses. */
@Service
public class FieldEncryptionService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom secureRandom = new SecureRandom();

    public FieldEncryptionService(
            @Value("${rentmate.security.field-encryption-key-b64:}") String base64Key) {
        this.key = resolveKey(base64Key);
    }

    public byte[] encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.allocate(IV_LENGTH + encrypted.length);
            buffer.put(iv);
            buffer.put(encrypted);
            return buffer.array();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt sensitive field", ex);
        }
    }

    public String decrypt(byte[] ciphertext) {
        if (ciphertext == null || ciphertext.length <= IV_LENGTH) {
            return null;
        }
        try {
            ByteBuffer buffer = ByteBuffer.wrap(ciphertext);
            byte[] iv = new byte[IV_LENGTH];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to decrypt sensitive field", ex);
        }
    }

    private SecretKey resolveKey(String base64Key) {
        try {
            if (base64Key != null
                    && !base64Key.isBlank()
                    && !base64Key.startsWith("replace_with_")) {
                byte[] decoded = Base64.getDecoder().decode(base64Key);
                if (decoded.length == 32) {
                    return new SecretKeySpec(decoded, "AES");
                }
            }
            // Local development fallback derived deterministically when no 32-byte key is configured.
            byte[] fallback =
                    MessageDigest.getInstance("SHA-256")
                            .digest("rentmate-local-dev-field-key".getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(fallback, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize field encryption key", ex);
        }
    }
}
