package com.suaoficina.auth;

import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Locale;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class Totp {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public String generateSecret() {
        byte[] bytes = new byte[20];
        random.nextBytes(bytes);
        StringBuilder secret = new StringBuilder(32);
        int buffer = 0;
        int bits = 0;
        for (byte value : bytes) {
            buffer = (buffer << 8) | (value & 255);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                secret.append(BASE32.charAt((buffer >> bits) & 31));
            }
        }
        return secret.toString();
    }

    public Long acceptedStep(String secret, String code, Long lastStep) {
        if (code == null || !code.matches("[0-9]{6}")) {
            return null;
        }
        long current = clock.instant().getEpochSecond() / 30;
        Long accepted = null;
        for (long step = current - 1; step <= current + 1; step++) {
            boolean matches = MessageDigest.isEqual(code.getBytes(StandardCharsets.US_ASCII),
                    generateCode(secret, step).getBytes(StandardCharsets.US_ASCII));
            if (matches && (lastStep == null || step > lastStep)) {
                accepted = step;
            }
        }
        return accepted;
    }

    public String generateCode(String secret, long step) {
        byte[] key = new byte[secret.length() * 5 / 8];
        int buffer = 0;
        int bits = 0;
        int index = 0;
        for (char character : secret.toCharArray()) {
            buffer = (buffer << 5) | BASE32.indexOf(character);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                key[index++] = (byte) (buffer >> bits);
            }
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int offset = hash[hash.length - 1] & 15;
            int value = ByteBuffer.wrap(hash, offset, 4).getInt() & Integer.MAX_VALUE;
            return String.format(Locale.ROOT, "%06d", value % 1000000);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Falha ao calcular código de verificação");
        }
    }
}
