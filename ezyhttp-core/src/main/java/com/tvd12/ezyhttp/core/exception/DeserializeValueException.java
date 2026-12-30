package com.tvd12.ezyhttp.core.exception;

import java.io.IOException;

import lombok.Getter;

@Getter
public class DeserializeValueException extends IOException {
    private static final long serialVersionUID = 351983342119059608L;

    public final String valueName;
    public final Object value;
    public final Class<?> outType;

    private static final int MAX_MESSAGE_VALUE_LENGTH = 100;

    public DeserializeValueException(
        String valueName,
        Object value,
        Class<?> outType,
        Exception e
    ) {
        super(
            "can't deserialize: " + valueName +
                " from: " + valueToString(value) +
                " to: " + outType.getSimpleName(),
            e
        );
        this.valueName = valueName;
        this.value = value;
        this.outType = outType;
    }

    private static String valueToString(Object value) {
        if (value == null) {
            return "null";
        }
        String string = String.valueOf(value);
        if (string.length() > MAX_MESSAGE_VALUE_LENGTH) {
            string = string.substring(0, MAX_MESSAGE_VALUE_LENGTH) + "...";
        }
        return string + "(" + value.getClass().getSimpleName() + ")";
    }
}
