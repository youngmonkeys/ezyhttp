package com.tvd12.ezyhttp.server.jetty;

import com.tvd12.ezyfox.io.EzyStrings;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import com.tvd12.ezyhttp.server.core.request.BufferedBodyHttpServletRequest;
import com.tvd12.ezyhttp.server.core.request.DeferredMultipartHttpServletRequest;
import org.eclipse.jetty.http.MultiPartFormInputStream;
import org.eclipse.jetty.server.Request;

import javax.servlet.MultipartConfigElement;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.Part;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public class BufferedBodyJettyRequest extends BufferedBodyHttpServletRequest {

    private final boolean multipart;
    private volatile MultiPartFormInputStream multiParts;
    private volatile Map<String, String[]> multipartParameters;

    public BufferedBodyJettyRequest(
        HttpServletRequest request,
        byte[] body,
        int maxParameterCount
    ) {
        super(request, body, maxParameterCount);
        this.multipart = DeferredMultipartHttpServletRequest
            .isMultipartRequest(this);
    }

    @Override
    public Collection<Part> getParts() throws IOException, ServletException {
        if (!multipart) {
            return super.getParts();
        }
        return getMultiParts().getParts();
    }

    @Override
    public Part getPart(String name) throws IOException, ServletException {
        if (!multipart) {
            return super.getPart(name);
        }
        return getMultiParts().getPart(name);
    }

    @Override
    public String getParameter(String name) {
        if (!multipart) {
            return super.getParameter(name);
        }
        String[] values = getMultipartParameters().get(name);
        return values != null && values.length > 0 ? values[0] : null;
    }

    @Override
    public Enumeration<String> getParameterNames() {
        if (!multipart) {
            return super.getParameterNames();
        }
        return Collections.enumeration(getMultipartParameters().keySet());
    }

    @Override
    public String[] getParameterValues(String name) {
        if (!multipart) {
            return super.getParameterValues(name);
        }
        String[] values = getMultipartParameters().get(name);
        return values != null ? values.clone() : null;
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        if (!multipart) {
            return super.getParameterMap();
        }
        Map<String, String[]> answer = new LinkedHashMap<>();
        for (Entry<String, String[]> e : getMultipartParameters().entrySet()) {
            answer.put(e.getKey(), e.getValue().clone());
        }
        return Collections.unmodifiableMap(answer);
    }

    private Map<String, String[]> getMultipartParameters() {
        if (multipartParameters == null) {
            multipartParameters = decodeMultipartParameters();
        }
        return multipartParameters;
    }

    private Map<String, String[]> decodeMultipartParameters() {
        Map<String, List<String>> valuesByName = new LinkedHashMap<>();
        decodeQueryInto(valuesByName, getQueryString());
        try {
            for (Part part : getMultiParts().getParts()) {
                if (part.getSubmittedFileName() != null) {
                    continue;
                }
                valuesByName
                    .computeIfAbsent(part.getName(), k -> new ArrayList<>())
                    .add(readPartAsString(part));
            }
        } catch (Exception e) {
            throw new HttpBadRequestException(
                Collections.singletonMap("multipart", "invalid"),
                e
            );
        }
        Map<String, String[]> answer = new LinkedHashMap<>();
        for (Entry<String, List<String>> e : valuesByName.entrySet()) {
            answer.put(e.getKey(), e.getValue().toArray(new String[0]));
        }
        return answer;
    }

    private String readPartAsString(Part part) throws IOException {
        Charset charset = partCharset();
        try (InputStream inputStream = part.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), charset);
        }
    }

    private Charset partCharset() {
        String encoding = getCharacterEncoding();
        try {
            return encoding != null
                ? Charset.forName(encoding)
                : StandardCharsets.UTF_8;
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }

    private MultiPartFormInputStream getMultiParts() {
        if (multiParts == null) {
            multiParts = new MultiPartFormInputStream(
                new ByteArrayInputStream(getBody()),
                getContentType(),
                multipartConfig(),
                null
            );
        }
        return multiParts;
    }

    private MultipartConfigElement multipartConfig() {
        MultipartConfigElement origin = (MultipartConfigElement) getRequest()
            .getAttribute(Request.MULTIPART_CONFIG_ELEMENT);
        long maxFileSize = origin != null ? origin.getMaxFileSize() : -1L;
        long maxRequestSize = origin != null ? origin.getMaxRequestSize() : -1L;
        return new MultipartConfigElement(
            "",
            maxFileSize,
            maxRequestSize,
            Integer.MAX_VALUE
        );
    }

    private static void decodeQueryInto(
        Map<String, List<String>> valuesByName,
        String queryString
    ) {
        if (EzyStrings.isBlank(queryString)) {
            return;
        }
        for (String keyValue : queryString.split("&")) {
            int index = keyValue.indexOf('=');
            String name = decode(
                index < 0 ? keyValue : keyValue.substring(0, index)
            );
            if (name.isEmpty()) {
                continue;
            }
            String value = index < 0
                ? EzyStrings.EMPTY_STRING
                : decode(keyValue.substring(index + 1));
            valuesByName
                .computeIfAbsent(name, k -> new ArrayList<>())
                .add(value);
        }
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, EzyStrings.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }
}
