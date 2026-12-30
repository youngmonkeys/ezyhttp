package com.tvd12.ezyhttp.core.test.json;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;

import org.testng.annotations.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.tvd12.ezyhttp.core.codec.DefaultStringDeserializer;
import com.tvd12.ezyhttp.core.json.DoubleArrayDeserializer;
import com.tvd12.test.assertion.Asserts;

import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

public class DoubleArrayDeserializerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    public void testWithString() {
        // given
        Map<String, String> map = Collections.singletonMap("value", "1,2,3");

        // when
        Value value = objectMapper.convertValue(map, Value.class);

        // then
        Asserts.assertEquals(value, new Value(new Double[]{1.0D, 2.0D, 3.0D}));
    }

    @Test
    public void testWithArray() {
        // given
        Map<String, double[]> map = Collections.singletonMap("value", new double[]{1, 2, 3});

        // when
        Value value = objectMapper.convertValue(map, Value.class);

        // then
        Asserts.assertEquals(value, new Value(new Double[]{1.0D, 2.0D, 3.0D}));
    }

    @Test
    public void registeredByModuleTest() throws Exception {
        // given
        ObjectMapper sut = new ObjectMapper().registerModule(
            new SimpleModule().addDeserializer(
                Double[].class,
                new DoubleArrayDeserializer()
            )
        );

        // when
        Double[] fromArray = sut.readValue("[1,null,3]", Double[].class);
        Double[] fromEmptyArray = sut.readValue("[]", Double[].class);
        Double[] fromString = sut.readValue("\"1, 2,3\"", Double[].class);

        // then
        Asserts.assertEquals(fromArray, new Double[]{1.0D, null, 3.0D});
        Asserts.assertEquals(fromEmptyArray.length, 0);
        Asserts.assertEquals(fromString, new Double[]{1.0D, 2.0D, 3.0D});
    }

    @Test
    public void tooManyItemsInStringTest() {
        // given
        String items = String.join(
            ",",
            Collections.nCopies(
                DefaultStringDeserializer.DEFAULT_MAX_ARRAY_LENGTH + 1,
                "1"
            )
        );

        // when
        Throwable e = Asserts.assertThrows(() ->
            objectMapper.readValue("{\"value\":\"" + items + "\"}", Value.class)
        );

        // then
        Asserts.assertTrue(e instanceof IOException);
    }

    @AllArgsConstructor
    @NoArgsConstructor
    public static class Value {

        @JsonDeserialize(using = DoubleArrayDeserializer.class)
        public Double[] value;
    }
}
