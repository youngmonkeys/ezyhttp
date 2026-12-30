package com.tvd12.ezyhttp.server.core.request;

import com.tvd12.ezyfox.io.EzyStrings;
import com.tvd12.ezyhttp.core.constant.ContentTypes;
import lombok.Getter;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import static com.tvd12.ezyfox.io.EzyStrings.EMPTY_STRING;
import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class DeferredFormHttpServletRequest
    extends HttpServletRequestWrapper {

    @Getter
    private volatile boolean contentAccessible;
    private Map<String, String[]> queryParameters;

    public DeferredFormHttpServletRequest(
        HttpServletRequest request
    ) {
        super(request);
    }

    public static boolean isFormUrlEncodedRequest(
        HttpServletRequest request
    ) {
        String contentType = ContentTypes.getContentType(
            request.getContentType()
        );
        return contentType != null
            && ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED
                .equalsIgnoreCase(contentType.trim());
    }

    public void allowContentAccess() {
        this.contentAccessible = true;
    }

    @Override
    public String getParameter(String name) {
        if (contentAccessible) {
            return super.getParameter(name);
        }
        String[] values = getQueryParameters().get(name);
        return values != null ? values[0] : null;
    }

    @Override
    public Enumeration<String> getParameterNames() {
        if (contentAccessible) {
            return super.getParameterNames();
        }
        return Collections.enumeration(getQueryParameters().keySet());
    }

    @Override
    public String[] getParameterValues(String name) {
        if (contentAccessible) {
            return super.getParameterValues(name);
        }
        String[] values = getQueryParameters().get(name);
        return values != null ? values.clone() : null;
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        if (contentAccessible) {
            return super.getParameterMap();
        }
        Map<String, String[]> answer = new LinkedHashMap<>();
        for (Entry<String, String[]> e : getQueryParameters().entrySet()) {
            answer.put(e.getKey(), e.getValue().clone());
        }
        return Collections.unmodifiableMap(answer);
    }

    private Map<String, String[]> getQueryParameters() {
        if (queryParameters == null) {
            queryParameters = decodeQueryString(getQueryString());
        }
        return queryParameters;
    }

    private static Map<String, String[]> decodeQueryString(
        String queryString
    ) {
        Map<String, List<String>> valuesByName = new LinkedHashMap<>();
        if (!isBlank(queryString)) {
            for (String keyValue : queryString.split("&")) {
                int index = keyValue.indexOf('=');
                String name = decode(
                    index < 0 ? keyValue : keyValue.substring(0, index)
                );
                if (name.isEmpty()) {
                    continue;
                }
                String value = index < 0
                    ? EMPTY_STRING
                    : decode(keyValue.substring(index + 1));
                valuesByName
                    .computeIfAbsent(name, k -> new ArrayList<>())
                    .add(value);
            }
        }
        Map<String, String[]> answer = new LinkedHashMap<>();
        for (Entry<String, List<String>> e : valuesByName.entrySet()) {
            answer.put(e.getKey(), e.getValue().toArray(new String[0]));
        }
        return answer;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, EzyStrings.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }
}
