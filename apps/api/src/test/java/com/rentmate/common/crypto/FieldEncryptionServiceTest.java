package com.rentmate.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class FieldEncryptionServiceTest {

    @Test
    void encryptsAndDecryptsRoundTripWithUniqueIv() {
        byte[] keyBytes = new byte[32];
        for (int i = 0; i < 32; i++) {
            keyBytes[i] = (byte) (i + 1);
        }
        FieldEncryptionService service =
                new FieldEncryptionService(Base64.getEncoder().encodeToString(keyBytes));

        String address = "Flat 402, Prestige Shantiniketan, Whitefield, Bengaluru 560048";
        byte[] first = service.encrypt(address);
        byte[] second = service.encrypt(address);

        assertThat(first).isNotEqualTo(second);
        assertThat(service.decrypt(first)).isEqualTo(address);
        assertThat(service.decrypt(second)).isEqualTo(address);
        assertThat(service.encrypt("   ")).isNull();
        assertThat(service.decrypt(null)).isNull();
    }
}
