package com.tvd12.ezyhttp.core.net;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.tvd12.ezyfox.io.EzyStrings;

public final class MapDecoder {

    private MapDecoder() {}

    public static Map<String, String> decodeFromBytes(byte[] bytes) throws IOException {
        String string = new String(bytes, StandardCharsets.UTF_8);
        return decodeFromString(string);
    }

    public static Map<String, String> decodeFromString(String string) throws IOException {
        Map<String, String> map = new HashMap<>();
        if (EzyStrings.isNoContent(string)) {
            return map;
        }
        String[] keyValues = string.split("&");
        for (String keyValue : keyValues) {
            int index = keyValue.indexOf('=');
            String key = URLDecoder.decode(
                index < 0 ? keyValue : keyValue.substring(0, index),
                EzyStrings.UTF_8
            );
            if (key.isEmpty()) {
                continue;
            }
            String value = index < 0
                ? EzyStrings.EMPTY_STRING
                : URLDecoder.decode(
                    keyValue.substring(index + 1),
                    EzyStrings.UTF_8
                );
            map.put(key, value);
        }
        return map;
    }
}
