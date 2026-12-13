package com.pasoclaro.api.security;

import com.pasoclaro.api.storage.ObjectHashes;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

@Component
public class SessionTokenService {
    private final SecureRandom random = new SecureRandom();
    public record Issued(String token, String hash) {
        @Override public String toString() { return "Issued[redacted]"; }
    }
    public Issued issue() {
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        return new Issued(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), ObjectHashes.sha256(bytes));
    }
    public boolean matches(String token, String storedHash) {
        if (storedHash == null || token == null || !token.matches("[A-Za-z0-9_-]{43}")) return false;
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(token);
            if (bytes.length != 32 || !Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(token)) return false;
            return MessageDigest.isEqual(HexFormat.of().parseHex(storedHash),
                    HexFormat.of().parseHex(ObjectHashes.sha256(bytes)));
        } catch (IllegalArgumentException e) { return false; }
    }
}
