package com.tvd12.ezyhttp.core.json;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.tvd12.ezyhttp.core.codec.SingletonStringDeserializer;

public class DoubleArrayDeserializer extends StdDeserializer<Double[]> {
    private static final long serialVersionUID = -4497810070359275209L;

    public DoubleArrayDeserializer() {
        super(Double[].class);
    }

    @Override
    public Double[] deserialize(
        JsonParser p,
        DeserializationContext ctxt
    ) throws IOException {
        if (p.currentTokenId() == JsonToken.VALUE_STRING.id()) {
            return SingletonStringDeserializer.getInstance().deserialize(
                p.getValueAsString(),
                Double[].class
            );
        }
        List<Double> values = ctxt.readValue(
            p,
            ctxt.getTypeFactory().constructCollectionType(
                ArrayList.class,
                Double.class
            )
        );
        return values.toArray(new Double[0]);
    }
}
