package com.tvd12.ezyhttp.core.test.codec;

import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.tvd12.ezyhttp.core.codec.JsonBodyConverter;
import com.tvd12.ezyhttp.core.json.ObjectMapperBuilder;
import com.tvd12.test.assertion.Asserts;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class JsonBodyConverterDosPerformanceTest {

    private final JsonBodyConverter converter = new JsonBodyConverter(
        new ObjectMapperBuilder().build()
    );

    private static final int ONE_MB = 1024 * 1024;
    private static final long MAX_REJECT_MILLIS = 1000;
    private static final long MAX_PARSE_MILLIS = 3000;

    @Test
    public void deepNestedArraysBodyTest() {
        String body = "{\"v\":" + repeat("[", ONE_MB / 2) + repeat("]", ONE_MB / 2) + "}";
        assertRejectedQuickly(body);
    }

    @Test
    public void deepNestedObjectsBodyTest() {
        int depth = ONE_MB / 6;
        String body = "{\"v\":" + repeat("{\"a\":", depth) + "1" + repeat("}", depth) + "}";
        assertRejectedQuickly(body);
    }

    @Test
    public void tooLongNumberBodyTest() {
        assertRejectedQuickly("{\"v\":" + repeat("9", 1001) + "}");
    }

    @Test
    public void tooLongNameBodyTest() {
        assertRejectedQuickly("{\"" + repeat("k", 60_000) + "\":1}");
    }

    @Test
    public void manyMaxDepthBranchesBodyTest() {
        String branch = repeat("[", 998) + repeat("]", 998) + ",";
        String body = "{\"v\":[" + repeat(branch, ONE_MB / branch.length()) + "1]}";
        assertParsedQuickly(body);
    }

    @Test
    public void manyLongNumbersBodyTest() {
        String body = "{\"v\":[" + repeat(repeat("9", 1000) + ",", 1000) + "1]}";
        assertParsedQuickly(body);
    }

    @Test
    public void hashCollisionKeysBodyTest() {
        StringBuilder body = new StringBuilder("{");
        String[] parts = {"Aa", "BB"};
        for (int i = 0; body.length() < ONE_MB; ++i) {
            if (i > 0) {
                body.append(',');
            }
            body.append('"');
            for (int j = 0; j < 16; ++j) {
                body.append(parts[(i >> j) & 1]);
            }
            body.append("\":1");
        }
        body.append('}');
        assertParsedQuickly(body.toString());
    }

    @Test
    public void manySmallTokensBodyTest() {
        assertParsedQuickly("{\"v\":[" + repeat("1,", ONE_MB / 2) + "1]}");
    }

    private void assertRejectedQuickly(String body) {
        long startTime = System.currentTimeMillis();
        Throwable thrown = Asserts.assertThrows(() -> deserialize(body));
        long elapsedTime = System.currentTimeMillis() - startTime;
        Throwable e = thrown.getCause() != null ? thrown.getCause() : thrown;
        Assert.assertTrue(
            e instanceof StreamConstraintsException, "expected StreamConstraintsException but was: " + e
        );
        Assert.assertTrue(
            elapsedTime < MAX_REJECT_MILLIS, "rejecting took too long: " + elapsedTime + " ms"
        );
    }

    private void assertParsedQuickly(String body) {
        long startTime = System.currentTimeMillis();
        Map<?, ?> result = deserialize(body);
        long elapsedTime = System.currentTimeMillis() - startTime;
        Asserts.assertNotNull(result);
        Assert.assertTrue(
            elapsedTime < MAX_PARSE_MILLIS, "parsing took too long: " + elapsedTime + " ms"
        );
    }

    private Map<?, ?> deserialize(String body) {
        try {
            return converter.deserialize(
                new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)),
                Map.class
            );
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String repeat(String value, int times) {
        StringBuilder builder = new StringBuilder(value.length() * times);
        for (int i = 0; i < times; ++i) {
            builder.append(value);
        }
        return builder.toString();
    }
}
