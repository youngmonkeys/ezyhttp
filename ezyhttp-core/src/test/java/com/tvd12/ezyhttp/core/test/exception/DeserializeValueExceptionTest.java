package com.tvd12.ezyhttp.core.test.exception;

import java.util.Collections;
import java.util.Map;

import org.testng.annotations.Test;

import com.tvd12.ezyhttp.core.exception.DeserializeValueException;
import com.tvd12.test.assertion.Asserts;

public class DeserializeValueExceptionTest {

    @Test
    public void test() {
        // given
        Exception e = new Exception("just test");

        // when
        DeserializeValueException sut = new DeserializeValueException(
            "hello",
            "world",
            Map.class,
            e
        );

        // then
        Asserts.assertEquals("hello", sut.getValueName());
        Asserts.assertEquals("world", sut.getValue());
        Asserts.assertEquals(Map.class, sut.getOutType());
        Asserts.assertEquals(e, sut.getCause());
    }

    @Test
    public void valueNull() {
        // given
        Exception e = new Exception("just test");

        // when
        DeserializeValueException sut = new DeserializeValueException(
            "hello",
            null,
            Map.class,
            e
        );

        // then
        Asserts.assertEquals("hello", sut.getValueName());
        Asserts.assertNull(sut.getValue());
        Asserts.assertEquals(Map.class, sut.getOutType());
        Asserts.assertEquals(e, sut.getCause());
    }

    @Test
    public void shortValueInMessageTest() {
        // given
        // when
        DeserializeValueException sut = new DeserializeValueException(
            "hello",
            "world",
            int.class,
            new Exception("just test")
        );

        // then
        Asserts.assertEquals(
            sut.getMessage(),
            "can't deserialize: hello from: world(String) to: int"
        );
    }

    @Test
    public void truncateLongValueInMessageTest() {
        // given
        String value = String.join("", Collections.nCopies(5000, "a"));
        String truncated = String.join("", Collections.nCopies(100, "a"));

        // when
        DeserializeValueException sut = new DeserializeValueException(
            "hello",
            value,
            int.class,
            new Exception("just test")
        );

        // then
        Asserts.assertEquals(
            sut.getMessage(),
            "can't deserialize: hello from: " + truncated + "...(String) to: int"
        );
        Asserts.assertEquals(sut.getValue(), value);
    }
}
