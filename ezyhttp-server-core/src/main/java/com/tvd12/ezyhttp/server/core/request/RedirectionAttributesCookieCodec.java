package com.tvd12.ezyhttp.server.core.request;

import com.tvd12.ezyhttp.server.core.constant.CoreConstants;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class RedirectionAttributesCookieCodec {

    private final byte[] secretKey;

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final int RANDOM_SECRET_KEY_LENGTH = 32;
    private static final char SIGNATURE_SEPARATOR = '.';
    private static final Base64.Encoder ENCODER =
        Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final RedirectionAttributesCookieCodec DEFAULT =
        new RedirectionAttributesCookieCodec(null);

    public RedirectionAttributesCookieCodec(String secret) {
        this.secretKey = isBlank(secret)
            ? newRandomSecretKey()
            : secret.getBytes(StandardCharsets.UTF_8);
    }

    public static RedirectionAttributesCookieCodec getDefault() {
        return DEFAULT;
    }

    public String encode(String value) {
        String payload = ENCODER.encodeToString(
            value.getBytes(StandardCharsets.UTF_8)
        );
        return payload + SIGNATURE_SEPARATOR + sign(payload);
    }

    public String decode(String cookieValue) {
        if (isBlank(cookieValue)) {
            return null;
        }
        int separatorIndex = cookieValue.lastIndexOf(SIGNATURE_SEPARATOR);
        if (separatorIndex <= 0) {
            return null;
        }
        String payload = cookieValue.substring(0, separatorIndex);
        String signature = cookieValue.substring(separatorIndex + 1);
        boolean valid = MessageDigest.isEqual(
            sign(payload).getBytes(StandardCharsets.US_ASCII),
            signature.getBytes(StandardCharsets.US_ASCII)
        );
        if (!valid) {
            return null;
        }
        try {
            return new String(DECODER.decode(payload), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public String toSetCookieHeader(String value, boolean secure) {
        return newSetCookieHeader(
            encode(value),
            CoreConstants.COOKIE_REDIRECT_ATTRIBUTES_MAX_AGE,
            secure
        );
    }

    public String toDeleteCookieHeader(boolean secure) {
        return newSetCookieHeader("", 0, secure);
    }

    private static String newSetCookieHeader(
        String value,
        int maxAge,
        boolean secure
    ) {
        StringBuilder builder = new StringBuilder()
            .append(CoreConstants.COOKIE_REDIRECT_ATTRIBUTES_NAME)
            .append('=')
            .append(value)
            .append("; Max-Age=")
            .append(maxAge)
            .append("; Path=/; HttpOnly; SameSite=Lax");
        if (secure) {
            builder.append("; Secure");
        }
        return builder.toString();
    }

    protected byte[] getSecretKey() {
        return secretKey;
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(getSecretKey(), HMAC_ALGORITHM));
            return ENCODER.encodeToString(
                mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII))
            );
        } catch (Exception e) {
            throw new IllegalStateException("can not sign redirection attributes", e);
        }
    }

    private static byte[] newRandomSecretKey() {
        byte[] answer = new byte[RANDOM_SECRET_KEY_LENGTH];
        new SecureRandom().nextBytes(answer);
        return answer;
    }
}
