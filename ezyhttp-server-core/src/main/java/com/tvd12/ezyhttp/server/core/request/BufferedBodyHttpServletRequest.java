package com.tvd12.ezyhttp.server.core.request;

import com.tvd12.ezyfox.io.EzyStrings;
import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;

import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import static com.tvd12.ezyfox.io.EzyStrings.EMPTY_STRING;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class BufferedBodyHttpServletRequest extends HttpServletRequestWrapper {

    private final byte[] body;
    private final int maxParameterCount;
    private volatile Map<String, String[]> parameters;

    public BufferedBodyHttpServletRequest(
        HttpServletRequest request,
        byte[] body
    ) {
        this(request, body, -1);
    }

    public BufferedBodyHttpServletRequest(
        HttpServletRequest request,
        byte[] body,
        int maxParameterCount
    ) {
        super(request);
        this.body = body;
        this.maxParameterCount = maxParameterCount;
    }

    protected byte[] getBody() {
        return body;
    }

    @Override
    public ServletInputStream getInputStream() {
        return new BufferedBodyServletInputStream(body);
    }

    @Override
    public BufferedReader getReader() {
        String encoding = getCharacterEncoding();
        Charset charset = encoding != null
            ? Charset.forName(encoding)
            : StandardCharsets.ISO_8859_1;
        return new BufferedReader(
            new InputStreamReader(new ByteArrayInputStream(body), charset)
        );
    }

    @Override
    public int getContentLength() {
        return body.length;
    }

    @Override
    public long getContentLengthLong() {
        return body.length;
    }

    @Override
    public String getParameter(String name) {
        String[] values = getParameters().get(name);
        return values != null && values.length > 0 ? values[0] : null;
    }

    @Override
    public Enumeration<String> getParameterNames() {
        return Collections.enumeration(getParameters().keySet());
    }

    @Override
    public String[] getParameterValues(String name) {
        String[] values = getParameters().get(name);
        return values != null ? values.clone() : null;
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, String[]> answer = new LinkedHashMap<>();
        for (Entry<String, String[]> e : getParameters().entrySet()) {
            answer.put(e.getKey(), e.getValue().clone());
        }
        return Collections.unmodifiableMap(answer);
    }

    private Map<String, String[]> getParameters() {
        if (parameters == null) {
            parameters = decodeParameters();
        }
        return parameters;
    }

    private Map<String, String[]> decodeParameters() {
        Map<String, List<String>> valuesByName = new LinkedHashMap<>();
        int parameterCount = decodeInto(valuesByName, getQueryString(), 0);
        if (isFormUrlEncoded()) {
            decodeInto(
                valuesByName,
                new String(body, bodyCharset()),
                parameterCount
            );
        }
        Map<String, String[]> answer = new LinkedHashMap<>();
        for (Entry<String, List<String>> e : valuesByName.entrySet()) {
            answer.put(e.getKey(), e.getValue().toArray(new String[0]));
        }
        return answer;
    }

    private boolean isFormUrlEncoded() {
        String contentType = ContentTypes.getContentType(getContentType());
        return contentType != null
            && ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED
                .equalsIgnoreCase(contentType.trim());
    }

    private Charset bodyCharset() {
        String encoding = getCharacterEncoding();
        try {
            return encoding != null
                ? Charset.forName(encoding)
                : StandardCharsets.UTF_8;
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }

    private int decodeInto(
        Map<String, List<String>> valuesByName,
        String data,
        int currentParameterCount
    ) {
        int parameterCount = currentParameterCount;
        if (isBlank(data)) {
            return parameterCount;
        }
        int length = data.length();
        int start = 0;
        while (start < length) {
            int end = data.indexOf('&', start);
            if (end < 0) {
                end = length;
            }
            String keyValue = data.substring(start, end);
            start = end + 1;
            int index = keyValue.indexOf('=');
            String name = decode(
                index < 0 ? keyValue : keyValue.substring(0, index)
            );
            if (name.isEmpty()) {
                continue;
            }
            ++parameterCount;
            if (maxParameterCount >= 0 && parameterCount > maxParameterCount) {
                throw new HttpBadRequestException(
                    Collections.singletonMap("parameters", "tooMany")
                );
            }
            String value = index < 0
                ? EMPTY_STRING
                : decode(keyValue.substring(index + 1));
            valuesByName
                .computeIfAbsent(name, k -> new ArrayList<>())
                .add(value);
        }
        return parameterCount;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, EzyStrings.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }

    private static class BufferedBodyServletInputStream
        extends ServletInputStream {

        private final ByteArrayInputStream inputStream;

        BufferedBodyServletInputStream(byte[] body) {
            this.inputStream = new ByteArrayInputStream(body);
        }

        @Override
        public int read() {
            return inputStream.read();
        }

        @SuppressWarnings("NullableProblems")
        @Override
        public int read(byte[] b, int off, int len) {
            return inputStream.read(b, off, len);
        }

        @Override
        public int available() {
            return inputStream.available();
        }

        @Override
        public boolean isFinished() {
            return inputStream.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            try {
                if (!isFinished()) {
                    readListener.onDataAvailable();
                }
                readListener.onAllDataRead();
            } catch (IOException e) {
                readListener.onError(e);
            }
        }
    }
}
