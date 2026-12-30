package com.careerradar.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * API tokens: "cr_" + 32 random bytes in Base64URL. Only the SHA-256 is stored.
 * A fast hash is enough here (unlike for passwords): 256 random bits cannot be guessed.
 */
public final class HashToken {

    public static final String PREFIJO = "cr_";

    private static final SecureRandom RANDOM = new SecureRandom();

    private HashToken() {
    }

    /** A new token. Show it to the user once; store only {@link #sha256Hex(String)}. */
    public static String generar() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return PREFIJO + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 in lowercase hex, as stored in usuarios.hash_token_api. */
    public static String sha256Hex(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
