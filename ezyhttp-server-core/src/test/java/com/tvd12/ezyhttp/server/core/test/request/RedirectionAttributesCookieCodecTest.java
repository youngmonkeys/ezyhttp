package com.tvd12.ezyhttp.server.core.test.request;

import com.tvd12.ezyfox.security.EzyBase64;
import com.tvd12.ezyhttp.server.core.request.RedirectionAttributesCookieCodec;
import com.tvd12.test.assertion.Asserts;
import com.tvd12.test.reflect.FieldUtil;
import org.testng.annotations.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class RedirectionAttributesCookieCodecTest {

    private static final String SECRET = "redirection-attributes-secret";
    private static final String VALUE = "{\"error\":{\"message\":\"xin ch\u00e0o <b>\"}}";

    @Test
    public void encodeDecodeTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);

        // when
        String encoded = sut.encode(VALUE);

        // then
        Asserts.assertEquals(sut.decode(encoded), VALUE);
        Asserts.assertTrue(encoded.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"));
    }

    @Test
    public void decodeOnOtherInstanceWithSameSecretTest() {
        // given
        String encoded = new RedirectionAttributesCookieCodec(SECRET)
            .encode(VALUE);
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);

        // when
        String actual = sut.decode(encoded);

        // then
        Asserts.assertEquals(actual, VALUE);
    }

    @Test
    public void decodeWithOtherSecretTest() {
        // given
        String encoded = new RedirectionAttributesCookieCodec(SECRET)
            .encode(VALUE);
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec("other-secret");

        // when
        String actual = sut.decode(encoded);

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void decodeWithRandomSecretsTest() {
        // given
        String encoded = new RedirectionAttributesCookieCodec(null)
            .encode(VALUE);
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(" ");

        // when
        String actual = sut.decode(encoded);

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void decodeTamperedPayloadTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);
        String encoded = sut.encode(VALUE);
        String signature = encoded.substring(encoded.lastIndexOf('.') + 1);
        String forgedPayload = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                "{\"redirectUri\":\"https://evil.com\"}"
                    .getBytes(StandardCharsets.UTF_8)
            );

        // when
        String actual = sut.decode(forgedPayload + "." + signature);

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void decodeTamperedSignatureTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);
        String encoded = sut.encode(VALUE);
        char lastChar = encoded.charAt(encoded.length() - 1);
        String tampered = encoded.substring(0, encoded.length() - 1)
            + (lastChar == 'A' ? 'B' : 'A');

        // when
        String actual = sut.decode(tampered);

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void decodeLegacyUnsignedValueTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);

        // when
        String actual = sut.decode(EzyBase64.encodeUtf(VALUE));

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void decodeInvalidValuesTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);

        // when
        // then
        Asserts.assertNull(sut.decode(null));
        Asserts.assertNull(sut.decode(""));
        Asserts.assertNull(sut.decode("no-signature"));
        Asserts.assertNull(sut.decode(".signature"));
        Asserts.assertNull(sut.decode("payload."));
    }

    @Test
    public void decodeSignedInvalidBase64PayloadTest() throws Exception {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);
        String payload = "@@@";

        // when
        String actual = sut.decode(payload + "." + sign(payload));

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void toSetCookieHeaderTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);

        // when
        String header = sut.toSetCookieHeader(VALUE, false);

        // then
        Asserts.assertEquals(
            header,
            "ezyRedirectAttributes=" + sut.encode(VALUE) +
                "; Max-Age=60; Path=/; HttpOnly; SameSite=Lax"
        );
    }

    @Test
    public void toSetCookieHeaderSecureTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);

        // when
        String header = sut.toSetCookieHeader(VALUE, true);

        // then
        Asserts.assertTrue(header.endsWith("; HttpOnly; SameSite=Lax; Secure"));
    }

    @Test
    public void toDeleteCookieHeaderTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            new RedirectionAttributesCookieCodec(SECRET);

        // when
        // then
        Asserts.assertEquals(
            sut.toDeleteCookieHeader(false),
            "ezyRedirectAttributes=; Max-Age=0; Path=/; HttpOnly; SameSite=Lax"
        );
        Asserts.assertEquals(
            sut.toDeleteCookieHeader(true),
            "ezyRedirectAttributes=; Max-Age=0; Path=/; HttpOnly; SameSite=Lax; Secure"
        );
    }

    @Test
    public void getDefaultTest() {
        // given
        RedirectionAttributesCookieCodec sut =
            RedirectionAttributesCookieCodec.getDefault();

        // when
        // then
        Asserts.assertTrue(sut == RedirectionAttributesCookieCodec.getDefault());
        Asserts.assertEquals(sut.decode(sut.encode(VALUE)), VALUE);
    }

    private static String sign(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(
            new SecretKeySpec(
                SECRET.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
            )
        );
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(
                mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII))
            );
    }

    @Test
    public void signErrorTest() {
        // given
        RedirectionAttributesCookieCodec sut = new RedirectionAttributesCookieCodec("secret");
        FieldUtil.setFieldValue(sut, "secretKey", new byte[0]);

        // when
        Throwable e = Asserts.assertThrows(() -> sut.encode(VALUE));

        // then
        Asserts.assertEqualsType(e, IllegalStateException.class);
    }
}
