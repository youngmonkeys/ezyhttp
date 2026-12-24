package com.tvd12.ezyhttp.server.core.request;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyfox.io.EzyStrings;
import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import com.tvd12.ezyhttp.core.net.PathVariables;
import com.tvd12.ezyhttp.server.core.constant.CoreConstants;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.servlet.AsyncContext;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.Map.Entry;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

@SuppressWarnings({"unchecked", "MethodCount"})
public class SimpleRequestArguments implements RequestArguments {

    @Setter
    protected boolean debug;
    @Setter
    @Getter
    protected HttpMethod method;
    @Setter
    @Getter
    protected String uriTemplate;
    @Setter
    protected ObjectMapper objectMapper;
    @Setter
    protected RedirectionAttributesCookieCodec redirectionAttributesCookieCodec =
        RedirectionAttributesCookieCodec.getDefault();
    @Getter
    protected HttpServletRequest request;
    @Getter
    protected HttpServletResponse response;
    protected Map<Object, Object> arguments;
    protected List<String> headerList;
    protected Map<String, String> headerMap;
    protected boolean headersLoaded;
    protected List<String> parameterList;
    protected Map<String, String> parameterMap;
    protected boolean parametersLoaded;
    protected boolean parametersContentAccessible;
    protected Map<String, String> pathVariableMap;
    protected List<Entry<String, String>> pathVariableList;
    protected Cookie[] cookies;
    protected Map<String, Cookie> cookieMap;
    @Getter
    protected Map<String, Object> redirectionAttributes;

    public static final boolean DEBUG = false;
    private static final Logger LOGGER =
        LoggerFactory.getLogger(SimpleRequestArguments.class);

    @Override
    public <T> T getArgument(Object key) {
        Object argument = arguments != null ? arguments.get(key) : null;
        if (argument == null && debug && DEBUG) {
            LOGGER.error("there is no value for argument: {}", key);
        }
        return (T) argument;
    }

    @Override
    public void setArgument(Object key, Object value) {
        if (arguments == null) {
            arguments = new HashMap<>();
        }
        arguments.put(key, value);
    }

    @Override
    public String getParameter(int index) {
        loadParametersIfNeed();
        if (parameterList == null || parameterList.size() <= index) {
            return null;
        }
        return parameterList.get(index);
    }

    @Override
    public String getParameter(String name) {
        return request != null
            ? joinParameterValues(request.getParameterValues(name))
            : null;
    }

    @Override
    public Map<String, String> getParameters() {
        loadParametersIfNeed();
        return parameterMap;
    }

    protected void loadParametersIfNeed() {
        boolean contentAccessible = isParameterContentAccessible();
        if (parametersLoaded
            && parametersContentAccessible == contentAccessible
        ) {
            return;
        }
        parametersLoaded = true;
        parametersContentAccessible = contentAccessible;
        parameterList = null;
        parameterMap = null;
        Enumeration<String> paramNames = request != null
            ? request.getParameterNames()
            : null;
        if (paramNames == null) {
            return;
        }
        while (paramNames.hasMoreElements()) {
            String paramName = paramNames.nextElement();
            String value = joinParameterValues(
                request.getParameterValues(paramName)
            );
            if (value == null) {
                continue;
            }
            if (parameterList == null) {
                parameterList = new ArrayList<>();
                parameterMap = new HashMap<>();
            }
            parameterList.add(value);
            parameterMap.put(paramName, value);
        }
    }

    protected boolean isParameterContentAccessible() {
        return !(request instanceof DeferredMultipartHttpServletRequest)
            || ((DeferredMultipartHttpServletRequest) request)
            .isContentAccessible();
    }

    protected static String joinParameterValues(String[] values) {
        if (values == null) {
            return null;
        }
        return values.length == 0
            ? ""
            : values.length == 1
                ? values[0]
                : String.join(",", values);
    }

    @Override
    public Map<String, String> getHeaders() {
        loadHeadersIfNeed();
        return headerMap;
    }

    protected void loadHeadersIfNeed() {
        if (headersLoaded) {
            return;
        }
        headersLoaded = true;
        Enumeration<String> headerNames = request != null
            ? request.getHeaderNames()
            : null;
        if (headerNames == null) {
            return;
        }
        while (headerNames.hasMoreElements()) {
            String headerName = headerNames.nextElement();
            String headerValue = request.getHeader(headerName);
            if (headerList == null) {
                headerList = new ArrayList<>();
                headerMap = new HashMap<>();
            }
            headerList.add(headerValue);
            headerMap.put(headerName, headerValue);
        }
    }

    @Override
    public String getHeader(int index) {
        loadHeadersIfNeed();
        if (headerList == null || headerList.size() <= index) {
            return null;
        }
        return headerList.get(index);
    }

    @Override
    public String getHeader(String name) {
        return request != null ? request.getHeader(name) : null;
    }

    @Override
    public String getPathVariable(int index) {
        fetchPathVariables();
        if (pathVariableList.size() <= index) {
            return null;
        }
        return pathVariableList.get(index).getValue();
    }

    @Override
    public String getPathVariable(String name) {
        fetchPathVariables();
        return pathVariableMap.get(name);
    }

    protected void fetchPathVariables() {
        if (pathVariableList == null) {
            pathVariableList = PathVariables.getVariables(
                uriTemplate,
                request.getRequestURI()
            );
            pathVariableMap = new HashMap<>();
            for (Entry<String, String> entry : pathVariableList) {
                pathVariableMap.put(entry.getKey(), entry.getValue());
            }
        }
    }

    public void setRequest(HttpServletRequest request) {
        this.request = request;
        this.setArgument(HttpServletRequest.class, request);
    }

    public void setResponse(HttpServletResponse response) {
        this.response = response;
        this.setArgument(HttpServletResponse.class, response);
    }

    @Override
    public String getContentType() {
        return ContentTypes.getContentType(request.getContentType());
    }

    @Override
    public String getRequestContentType() {
        return request.getContentType();
    }

    @Override
    public int getContentLength() {
        return request.getContentLength();
    }

    @Override
    public InputStream getInputStream() throws IOException {
        return request.getInputStream();
    }

    public void setCookies(Cookie[] cookies) {
        if (cookies == null || cookies.length == 0) {
            return;
        }
        this.cookies = cookies;
        this.cookieMap = new HashMap<>();
        for (Cookie cookie : cookies) {
            Cookie old = cookieMap.get(cookie.getName());
            if (old == null || EzyStrings.isBlank(old.getValue())) {
                cookieMap.put(cookie.getName(), cookie);
            }
        }
    }

    @Override
    public String getCookieValue(int index) {
        if (cookies == null || cookies.length <= index) {
            return null;
        }
        String cookieName = cookies[index].getName();
        Cookie cookie = cookieMap.get(cookieName);
        return cookie.getValue();
    }

    @Override
    public String getCookieValue(String name) {
        Cookie cookie = getCookie(name);
        return cookie != null ? cookie.getValue() : null;
    }

    @Override
    public Cookie getCookie(String name) {
        return cookieMap != null ? cookieMap.get(name) : null;
    }

    @Override
    public String getRequestValue(String argumentName) {
        String value = getParameter(argumentName);
        if (isBlank(value)) {
            value = getHeader(argumentName);
        }
        if (isBlank(value)) {
            value = getCookieValue(argumentName);
        }
        if (isBlank(value)) {
            value = getPathVariable(argumentName);
        }
        if (isBlank(value)) {
            value = Objects.toString(
                request.getAttribute(argumentName),
                null
            );
        }
        if (isBlank(value)) {
            value = getArgument(argumentName);
        }
        return value;
    }

    public void setRedirectionAttributesFromCookie() {
        Cookie cookie = getCookie(CoreConstants
            .COOKIE_REDIRECT_ATTRIBUTES_NAME);
        if (cookie == null) {
            return;
        }
        try {
            String value = redirectionAttributesCookieCodec.decode(
                cookie.getValue()
            );
            if (value != null) {
                this.redirectionAttributes = objectMapper.readValue(
                    value,
                    Map.class
                );
            }
        } catch (Exception e) {
            // do nothing
        }
        response.addHeader(
            "Set-Cookie",
            redirectionAttributesCookieCodec.toDeleteCookieHeader(
                request != null && request.isSecure()
            )
        );
    }

    @Override
    public <T> T getRedirectionAttribute(String name) {
        if (redirectionAttributes == null) {
            return null;
        }
        return (T) redirectionAttributes.get(name);
    }

    @Override
    public <T> T getRedirectionAttribute(
        String name,
        Class<T> outType
    ) {
        Object value = getRedirectionAttribute(name);
        return value != null
            ? objectMapper.convertValue(value, outType)
            : null;
    }

    @Override
    public AsyncContext getAsyncContext() {
        return request.getAsyncContext();
    }

    @Override
    public boolean isAsyncStarted() {
        return request.isAsyncStarted();
    }

    @Override
    public void release() {
        this.parametersLoaded = false;
        this.parametersContentAccessible = false;
        this.headersLoaded = false;
        if (arguments != null) {
            arguments.clear();
        }
        if (headerList != null) {
            headerList.clear();
        }
        if (headerMap != null) {
            headerMap.clear();
        }
        if (parameterList != null) {
            parameterList.clear();
        }
        if (parameterMap != null) {
            parameterMap.clear();
        }
        if (cookieMap != null) {
            cookieMap.clear();
        }
        if (pathVariableList != null) {
            pathVariableList.clear();
        }
        if (pathVariableMap != null) {
            pathVariableMap.clear();
        }
        if (redirectionAttributes != null) {
            redirectionAttributes.clear();
        }
        this.arguments = null;
        this.headerList = null;
        this.headerMap = null;
        this.parameterList = null;
        this.parameterMap = null;
        this.cookies = null;
        this.cookieMap = null;
        this.pathVariableList = null;
        this.pathVariableMap = null;
        this.request = null;
        this.response = null;
        this.objectMapper = null;
        this.redirectionAttributes = null;
    }
}
