package com.tvd12.ezyhttp.server.graphql.test.performance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyhttp.core.codec.JsonBodyConverter;
import com.tvd12.ezyhttp.core.json.ObjectMapperBuilder;
import com.tvd12.ezyhttp.server.graphql.data.GraphQLRequest;
import com.tvd12.ezyhttp.server.graphql.exception.GraphQLObjectMapperException;
import com.tvd12.ezyhttp.server.graphql.json.GraphQLObjectMapperFactory;
import com.tvd12.ezyhttp.server.graphql.scheme.GraphQLSchemaParser;
import com.tvd12.test.assertion.Asserts;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class GraphQLDosPerformanceTest {

    private final ObjectMapper bodyObjectMapper = new ObjectMapperBuilder().build();
    private final JsonBodyConverter bodyConverter = new JsonBodyConverter(bodyObjectMapper);
    private final GraphQLSchemaParser parser = new GraphQLSchemaParser(
        new GraphQLObjectMapperFactory().newObjectMapper()
    );

    private static final int REPORTED_DEPTH = 330_000;
    private static final int MAX_QUERY_LENGTH = GraphQLSchemaParser.DEFAULT_MAX_QUERY_LENGTH;

    @Test
    public void reportedPayloadIsRejectedQuicklyTest() throws Exception {
        // given
        byte[] body = newBody(newNestedQuery(REPORTED_DEPTH), null, null);
        Asserts.assertTrue(body.length > 900_000);

        // when
        long startTime = System.currentTimeMillis();
        for (int i = 0; i < 4; ++i) {
            Throwable e = Asserts.assertThrows(() -> handle(body));
            Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        }
        long elapsedTime = System.currentTimeMillis() - startTime;

        // then
        Assert.assertTrue(
            elapsedTime < 2000, "4 reported payloads took: " + elapsedTime + " ms"
        );
    }

    @Test
    public void reportedPayloadWithOperationNameIsRejectedQuicklyTest() throws Exception {
        // given
        byte[] body = newBody("query a " + newNestedQuery(REPORTED_DEPTH), "a", null);

        // when
        long startTime = System.currentTimeMillis();
        Throwable e = Asserts.assertThrows(() -> handle(body));
        long elapsedTime = System.currentTimeMillis() - startTime;

        // then
        Asserts.assertEqualsType(e, GraphQLObjectMapperException.class);
        Assert.assertTrue(elapsedTime < 1000, "took: " + elapsedTime + " ms");
    }

    @Test
    public void thirtyConcurrentReportedPayloadsTest() throws Exception {
        // given
        byte[] body = newBody(newNestedQuery(REPORTED_DEPTH), null, null);
        ExecutorService executorService = Executors.newFixedThreadPool(4);
        List<Future<Throwable>> futures = new ArrayList<>();

        // when
        long startTime = System.currentTimeMillis();
        try {
            for (int i = 0; i < 30; ++i) {
                futures.add(
                    executorService.submit(() -> Asserts.assertThrows(() -> handle(body)))
                );
            }
            for (Future<Throwable> future : futures) {
                Asserts.assertEqualsType(future.get(), GraphQLObjectMapperException.class);
            }
        } finally {
            executorService.shutdown();
        }
        long elapsedTime = System.currentTimeMillis() - startTime;

        // then
        Assert.assertTrue(
            elapsedTime < 5000, "30 concurrent reported payloads took: " + elapsedTime + " ms"
        );
    }

    @Test
    public void deepNestedVariablesAreRejectedQuicklyTest() {
        // given
        int depth = 500_000;
        String variables = "{\"v\":" + repeat("[", depth) + repeat("]", depth) + "}";
        byte[] body = (
            "{\"query\":\"{me{id}}\",\"variables\":" + variables + "}"
        ).getBytes(StandardCharsets.UTF_8);

        // when
        long startTime = System.currentTimeMillis();
        Throwable e = Asserts.assertThrows(() -> handle(body));
        long elapsedTime = System.currentTimeMillis() - startTime;

        // then
        Asserts.assertNotNull(e);
        Assert.assertTrue(elapsedTime < 1000, "took: " + elapsedTime + " ms");
    }

    @Test
    public void worstCasePayloadsWithinDefaultLimitsTest() throws Exception {
        // given
        Map<String, String[]> payloads = new LinkedHashMap<>();
        payloads.put("max depth branches", new String[] {
            fit("{", "a{b{c{d{e{f{g{h{i{j{k{l{m{n{o{p{q{r{s}}}}}}}}}}}}}}}}}}} ", "}"), null
        });
        payloads.put("max fields", new String[] {"{me{" + repeat("f ", 1999) + "}}", null});
        payloads.put("long field name", new String[] {"{me{" + repeat("a", MAX_QUERY_LENGTH - 10) + "}}", null});
        payloads.put("whitespaces", new String[] {"{me{id" + repeat(" \t\n,+", (MAX_QUERY_LENGTH - 10) / 5) + "}}", null});
        payloads.put("many arguments", new String[] {
            "{me{" + repeat("f(a:{\"b\":[1,2,3],\"c\":\"xx\"}) ", 1999) + "}}", null
        });
        payloads.put("deep json argument", new String[] {
            "{me(a:" + repeat("[", 49_000) + repeat("]", 49_000) + "){id}}", null
        });
        payloads.put("many variables", new String[] {"{me(a:[" + repeat("$x,", 33_000) + "1]){id}}", null});
        payloads.put("many top level queries", new String[] {fit("", "{me}", ""), null});
        payloads.put("many top level fields", new String[] {fit("{", "me ", "}"), null});
        payloads.put("unclosed parentheses", new String[] {fit("{me", "(", "}"), null});
        payloads.put("repeated operation name", new String[] {fit("query", " a", ""), "a"});
        payloads.put("repeated operation name then brace", new String[] {fit("", "a ", "{x}"), "a"});
        payloads.put("operation name in unclosed braces", new String[] {fit("query", " a{", ""), "a"});
        Map<String, Object> variables = Collections.singletonMap("x", 1);

        for (Map.Entry<String, String[]> entry : payloads.entrySet()) {
            String query = entry.getValue()[0];
            String operationName = entry.getValue()[1];
            Assert.assertTrue(query.length() <= MAX_QUERY_LENGTH, entry.getKey());

            // when
            long startTime = System.currentTimeMillis();
            for (int i = 0; i < 10; ++i) {
                try {
                    parser.parseQuery(query, operationName, variables);
                } catch (GraphQLObjectMapperException e) {
                    Asserts.assertNotNull(e.getErrors());
                }
            }
            long elapsedTime = System.currentTimeMillis() - startTime;

            // then
            Assert.assertTrue(
                elapsedTime < 1000, entry.getKey() + ": 10 requests took: " + elapsedTime + " ms"
            );
        }
    }

    private void handle(byte[] body) throws Exception {
        GraphQLRequest request = bodyConverter.deserialize(
            new ByteArrayInputStream(body),
            GraphQLRequest.class
        );
        parser.parseQuery(
            request.getQuery(),
            request.getOperationName(),
            request.getVariables()
        );
    }

    private byte[] newBody(
        String query,
        String operationName,
        Map<String, Object> variables
    ) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        body.put("operationName", operationName);
        body.put("variables", variables);
        return bodyObjectMapper.writeValueAsBytes(body);
    }

    private static String newNestedQuery(int depth) {
        return "{" + repeat("a{", depth) + repeat("}", depth) + "}";
    }

    private static String fit(String prefix, String unit, String suffix) {
        int times = (MAX_QUERY_LENGTH - prefix.length() - suffix.length()) / unit.length();
        return prefix + repeat(unit, times) + suffix;
    }

    private static String repeat(String value, int times) {
        StringBuilder builder = new StringBuilder(value.length() * times);
        for (int i = 0; i < times; ++i) {
            builder.append(value);
        }
        return builder.toString();
    }
}
