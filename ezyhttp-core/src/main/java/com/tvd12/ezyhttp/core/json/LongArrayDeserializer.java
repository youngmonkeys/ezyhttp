package com.tvd12.ezyhttp.core.json;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.tvd12.ezyhttp.core.codec.SingletonStringDeserializer;

public class LongArrayDeserializer extends StdDeserializer<Long[]> {
    private static final long serialVersionUID = -4497810070359275209L;

    public LongArrayDeserializer() {
        super(Long[].class);
    }

    @Override
    public Long[] deserialize(
        JsonParser p,
        DeserializationContext ctxt
    ) throws IOException {
        if (p.currentTokenId() == JsonToken.VALUE_STRING.id()) {
            return SingletonStringDeserializer.getInstance().deserialize(
                p.getValueAsString(),
                Long[].class
            );
        }
        List<Long> values = ctxt.readValue(
            p,
            ctxt.getTypeFactory().constructCollectionType(
                ArrayList.class,
                Long.class
            )
        );
        return values.toArray(new Long[0]);
    }
}
