package com.tvd12.ezyhttp.core.test.codec;

import com.tvd12.ezyhttp.core.codec.DefaultStringDeserializer;
import com.tvd12.ezyhttp.core.codec.StringMapper;
import com.tvd12.test.assertion.Asserts;
import org.testng.annotations.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class DefaultStringDeserializerTest {

    @Test
    public void deserializeNumberAtMaxLengthTest() throws Exception {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer();
        String value = repeat("9", DefaultStringDeserializer.MAX_NUMBER_LENGTH);

        // when
        BigInteger bigInteger = sut.deserialize(value, BigInteger.class);
        BigDecimal bigDecimal = sut.deserialize(value, BigDecimal.class);

        // then
        Asserts.assertEquals(bigInteger, new BigInteger(value));
        Asserts.assertEquals(bigDecimal, new BigDecimal(value));
    }

    @Test
    public void deserializeTooLongNumberTest() {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer();
        String value = repeat("9", DefaultStringDeserializer.MAX_NUMBER_LENGTH + 1);

        // when
        Throwable e1 = Asserts.assertThrows(() ->
            sut.deserialize(value, BigInteger.class)
        );
        Throwable e2 = Asserts.assertThrows(() ->
            sut.deserialize(value, BigDecimal.class)
        );
        Throwable e3 = Asserts.assertThrows(() ->
            sut.deserialize(value, List.class, BigDecimal.class)
        );

        // then
        Asserts.assertEqualsType(e1, IOException.class);
        Asserts.assertEqualsType(e1.getCause(), IllegalArgumentException.class);
        Asserts.assertEqualsType(e2, IOException.class);
        Asserts.assertEqualsType(e2.getCause(), IllegalArgumentException.class);
        Asserts.assertEqualsType(e3, IOException.class);
    }

    @Test
    public void deserializeArrayAtMaxLengthTest() throws Exception {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer(3);

        // when
        String[] strings = sut.deserialize("a, b,c", String[].class);
        int[] ints = sut.deserialize("1,2,3", int[].class);
        List<?> longs = sut.deserialize("1,2,3", List.class, Long.class);

        // then
        Asserts.assertEquals(String.join("|", strings), "a|b|c");
        Asserts.assertEquals(ints, new int[] {1, 2, 3});
        Asserts.assertEquals(longs.size(), 3);
    }

    @Test
    public void deserializeTooLongArrayTest() {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer(3);

        // when
        Throwable e1 = Asserts.assertThrows(() ->
            sut.deserialize("1,2,3,4", String[].class)
        );
        Throwable e2 = Asserts.assertThrows(() ->
            sut.deserialize("1,2,3,4", int[].class)
        );
        Throwable e3 = Asserts.assertThrows(() ->
            sut.deserialize("1,2,3,4", List.class, Long.class)
        );
        Throwable e4 = Asserts.assertThrows(() ->
            sut.deserialize("1,2,3,4", Set.class, Long.class)
        );

        // then
        Asserts.assertEqualsType(e1, IOException.class);
        Asserts.assertEqualsType(e2, IOException.class);
        Asserts.assertEqualsType(e3, IllegalArgumentException.class);
        Asserts.assertEqualsType(e4, IllegalArgumentException.class);
    }

    @Test
    public void deserializeArrayWithDefaultMaxLengthTest() throws Exception {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer();
        int maxLength = DefaultStringDeserializer.DEFAULT_MAX_ARRAY_LENGTH;
        String value = String.join(",", Collections.nCopies(maxLength, "1"));

        // when
        int[] actual = sut.deserialize(value, int[].class);
        Throwable e = Asserts.assertThrows(() ->
            sut.deserialize(value + ",1", int[].class)
        );

        // then
        Asserts.assertEquals(actual.length, maxLength);
        Asserts.assertEqualsType(e, IOException.class);
    }

    @Test
    public void deserializeUnlimitedArrayTest() throws Exception {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer(-1);
        int length = DefaultStringDeserializer.DEFAULT_MAX_ARRAY_LENGTH + 1;
        String value = String.join(",", Collections.nCopies(length, "1"));

        // when
        int[] actual = sut.deserialize(value, int[].class);

        // then
        Asserts.assertEquals(actual.length, length);
    }

    @Test
    public void truncateValueInErrorMessageTest() {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer();

        // when
        Throwable e1 = Asserts.assertThrows(() ->
            sut.deserialize("abc", int.class)
        );
        Throwable e2 = Asserts.assertThrows(() ->
            sut.deserialize(repeat("a", 5000), int.class)
        );

        // then
        Asserts.assertEquals(
            e1.getMessage(),
            "can't deserialize value: abc to: int"
        );
        Asserts.assertEquals(
            e2.getMessage(),
            "can't deserialize value: " + repeat("a", 100) + "... to: int"
        );
    }

    @Test
    public void nullValueInErrorMessageTest() {
        // given
        DefaultStringDeserializer sut = new DefaultStringDeserializer() {
            @Override
            protected Map<Class<?>, StringMapper> defaultMappers() {
                Map<Class<?>, StringMapper> map = super.defaultMappers();
                map.put(int.class, Integer::parseInt);
                return map;
            }
        };

        // when
        Throwable e = Asserts.assertThrows(() ->
            sut.deserialize(null, int.class)
        );

        // then
        Asserts.assertEqualsType(e, IOException.class);
        Asserts.assertEquals(
            e.getMessage(),
            "can't deserialize value: null to: int"
        );
    }

    private static String repeat(String value, int count) {
        return String.join("", Collections.nCopies(count, value));
    }
}
