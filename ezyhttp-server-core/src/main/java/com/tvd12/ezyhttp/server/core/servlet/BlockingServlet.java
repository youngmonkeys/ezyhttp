package com.tvd12.ezyhttp.server.core.servlet;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyfox.io.EzyCollections;
import com.tvd12.ezyfox.io.EzyStrings;
import com.tvd12.ezyfox.reflect.EzyClassTree;
import com.tvd12.ezyhttp.core.codec.BodySerializer;
import com.tvd12.ezyhttp.core.concurrent.HttpThreadFactory;
import com.tvd12.ezyhttp.core.codec.DataConverters;
import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.core.data.MultiValueMap;
import com.tvd12.ezyhttp.core.exception.DeserializeValueException;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import com.tvd12.ezyhttp.core.response.ResponseEntity;
import com.tvd12.ezyhttp.server.core.constant.CoreConstants;
import com.tvd12.ezyhttp.server.core.handler.RequestHandler;
import com.tvd12.ezyhttp.server.core.handler.RequestResponseWatcher;
import com.tvd12.ezyhttp.server.core.handler.UncaughtExceptionHandler;
import com.tvd12.ezyhttp.server.core.handler.UnhandledErrorHandler;
import com.tvd12.ezyhttp.server.core.interceptor.RequestInterceptor;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.core.manager.ExceptionHandlerManager;
import com.tvd12.ezyhttp.server.core.manager.InterceptorManager;
import com.tvd12.ezyhttp.server.core.manager.RequestHandlerManager;
import com.tvd12.ezyhttp.server.core.manager.RequestURIManager;
import com.tvd12.ezyhttp.server.core.request.BufferedBodyHttpServletRequest;
import com.tvd12.ezyhttp.server.core.request.DeferredFormHttpServletRequest;
import com.tvd12.ezyhttp.server.core.request.DeferredMultipartHttpServletRequest;
import com.tvd12.ezyhttp.server.core.request.RedirectionAttributesCookieCodec;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import com.tvd12.ezyhttp.server.core.request.SimpleRequestArguments;
import com.tvd12.ezyhttp.server.core.response.NoBodyHttpServletResponse;
import com.tvd12.ezyhttp.server.core.response.SecureCookieHttpServletResponse;
import com.tvd12.ezyhttp.server.core.view.Redirect;
import com.tvd12.ezyhttp.server.core.view.View;
import com.tvd12.ezyhttp.server.core.view.ViewContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.servlet.AsyncContext;
import javax.servlet.AsyncListener;
import javax.servlet.ServletException;
import javax.servlet.ServletOutputStream;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URLDecoder;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;

import static com.tvd12.ezyhttp.server.core.request.DeferredFormHttpServletRequest.isFormUrlEncodedRequest;
import static com.tvd12.ezyhttp.server.core.request.DeferredMultipartHttpServletRequest.isMultipartRequest;

public class BlockingServlet extends HttpServlet {
    private static final long serialVersionUID = -3874017929628817672L;

    private boolean debug;
    private int managementPort;
    private boolean exposeManagementURIs;
    private boolean requireMultipartAccept;
    private boolean secureCookieEnable;
    private int asyncDefaultTimeout;
    private int requestBodyTimeout;
    private boolean requestBodyNonBlockingRead;
    protected transient ScheduledExecutorService requestBodyTimeoutScheduler;
    protected ViewContext viewContext;
    protected RedirectionAttributesCookieCodec redirectionAttributesCookieCodec;
    protected ObjectMapper objectMapper;
    protected DataConverters dataConverters;
    protected ComponentManager componentManager;
    protected InterceptorManager interceptorManager;
    protected RequestURIManager requestURIManager;
    protected RequestHandlerManager requestHandlerManager;
    protected ExceptionHandlerManager exceptionHandlerManager;
    protected UnhandledErrorHandler unhandledErrorHandler;
    protected List<Class<?>> handledExceptionClasses;
    protected List<RequestResponseWatcher> requestResponseWatchers;
    protected Map<Class<?>, UncaughtExceptionHandler> uncaughtExceptionHandlers;

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private static final String SET_COOKIE_HEADER = "Set-Cookie";
    private static final String TRANSFER_ENCODING_HEADER = "Transfer-Encoding";
    private static final String CHUNKED = "chunked";
    private static final String CONTENT_TYPE_OPTIONS_HEADER = "X-Content-Type-Options";
    private static final String NOSNIFF = "nosniff";
    private static final String TEXT_PLAIN_UTF8_CONTENT_TYPE = "text/plain; charset=UTF-8";

    public BlockingServlet(ComponentManager componentManager) {
        this.componentManager = componentManager;
    }

    @Override
    public void init() {
        this.debug = componentManager.isDebug();
        this.managementPort = componentManager.getManagementPort();
        this.exposeManagementURIs = componentManager.isExposeManagementURIs();
        this.requireMultipartAccept = componentManager.isRequireMultipartAccept();
        this.secureCookieEnable = componentManager.isSecureCookieEnable();
        this.asyncDefaultTimeout = componentManager.getAsyncDefaultTimeout();
        this.requestBodyTimeout = componentManager.getRequestBodyTimeout();
        this.requestBodyNonBlockingRead = componentManager.isRequestBodyNonBlockingRead();
        if (requestBodyNonBlockingRead && requestBodyTimeout > 0) {
            this.requestBodyTimeoutScheduler = newRequestBodyTimeoutScheduler();
        }
        this.viewContext = componentManager.getViewContext();
        this.redirectionAttributesCookieCodec =
            componentManager.getRedirectionAttributesCookieCodec();
        this.objectMapper = componentManager.getObjectMapper();
        this.dataConverters = componentManager.getDataConverters();
        this.interceptorManager = componentManager.getInterceptorManager();
        this.requestHandlerManager = componentManager.getRequestHandlerManager();
        this.requestURIManager = requestHandlerManager.getRequestURIManager();
        this.exceptionHandlerManager = componentManager.getExceptionHandlerManager();
        this.requestResponseWatchers = componentManager.getRequestResponseWatchers();
        this.addDefaultExceptionHandlers();
        this.unhandledErrorHandler = componentManager.getUnhandledErrorHandler();
        this.uncaughtExceptionHandlers = exceptionHandlerManager.getUncaughtExceptionHandlers();
        this.handledExceptionClasses =
            new EzyClassTree(uncaughtExceptionHandlers.keySet()).toList();
    }

    @Override
    protected void doGet(
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {
        doHandleRequest(HttpMethod.GET, request, response);
    }

    @Override
    protected void doHead(
        HttpServletRequest request,
        HttpServletResponse response
    ) throws ServletException, IOException {
        if (hasHeadRequestHandler(request)) {
            doHandleRequest(
                HttpMethod.HEAD,
                request,
                new NoBodyHttpServletResponse(response)
            );
        } else {
            super.doHead(request, response);
        }
    }

    private boolean hasHeadRequestHandler(
        HttpServletRequest request
    ) throws IOException {
        String requestURI = request.getRequestURI();
        String matchedURI = requestHandlerManager.getMatchedURI(
            HttpMethod.HEAD,
            requestURI
        );
        if (matchedURI == null) {
            matchedURI = requestHandlerManager.getMatchedURI(
                HttpMethod.HEAD,
                URLDecoder.decode(requestURI, EzyStrings.UTF_8)
            );
        }
        if (matchedURI == null) {
            return false;
        }
        boolean isManagementURI = requestURIManager.isManagementURI(
            HttpMethod.HEAD,
            matchedURI
        );
        return requestHandlerManager.getHandler(
            HttpMethod.HEAD,
            matchedURI,
            isManagementURI
        ) != RequestHandler.EMPTY;
    }

    @Override
    protected void doPost(
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {
        doHandleRequest(HttpMethod.POST, request, response);
    }

    @Override
    protected void doPut(
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {
        doHandleRequest(HttpMethod.PUT, request, response);
    }

    @Override
    protected void doDelete(
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {
        doHandleRequest(HttpMethod.DELETE, request, response);
    }

    @Override
    protected void doTrace(
        HttpServletRequest request,
        HttpServletResponse response
    ) {
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    private void doHandleRequest(
        HttpMethod method,
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {
        if (isMultipartRequest(request)) {
            request = new DeferredMultipartHttpServletRequest(request);
        } else if (isFormUrlEncodedRequest(request)) {
            request = new DeferredFormHttpServletRequest(request);
        }
        if (secureCookieEnable && request.isSecure()) {
            response = new SecureCookieHttpServletResponse(response);
        }
        try {
            watchRequest(method, request);
            handleRequest(method, request, response);
        } finally {
            if (!request.isAsyncStarted()) {
                watchResponse(method, request, response);
            }
        }
    }

    private void watchRequest(
        HttpMethod method,
        HttpServletRequest request
    ) {
        for (RequestResponseWatcher watcher : requestResponseWatchers) {
            watcher.watchRequest(method, request);
        }
    }

    private void watchResponse(
        HttpMethod method,
        HttpServletRequest request,
        HttpServletResponse response
    ) {
        for (RequestResponseWatcher watcher : requestResponseWatchers) {
            watcher.watchResponse(method, request, response);
        }
    }

    @SuppressWarnings("MethodLength")
    protected void handleRequest(
        HttpMethod method,
        HttpServletRequest request,
        HttpServletResponse response
    ) throws IOException {
        String requestURI = request.getRequestURI();
        String matchedURI = requestHandlerManager.getMatchedURI(method, requestURI);
        if (matchedURI == null) {
            requestURI = URLDecoder.decode(requestURI, EzyStrings.UTF_8);
            matchedURI = requestHandlerManager.getMatchedURI(method, requestURI);
            if (matchedURI == null) {
                if (!handleError(method, request, response, HttpServletResponse.SC_NOT_FOUND)) {
                    responseString(response, "uri " + requestURI + " not found");
                }
                return;
            }
        }
        request.setAttribute(CoreConstants.ATTRIBUTE_MATCHED_URI, matchedURI);
        boolean isManagementURI = requestURIManager.isManagementURI(method, matchedURI);
        if (isManagementURI
            && !exposeManagementURIs
            && request.getLocalPort() != managementPort
        ) {
            handleError(method, request, response, HttpServletResponse.SC_NOT_FOUND);
            logger.warn(
                "a normal client's not allowed call to: {}, " +
                "please check your proxy configuration", requestURI
            );
            return;
        }
        RequestHandler requestHandler =
            requestHandlerManager.getHandler(method, matchedURI, isManagementURI);
        if (requestHandler == RequestHandler.EMPTY) {
            if (!handleError(method, request, response,
                HttpServletResponse.SC_METHOD_NOT_ALLOWED)) {
                responseString(response, "method " + method + " not allowed");
            }
            return;
        }
        if (!isAcceptableContentType(request, requestHandler)) {
            boolean handled = handleError(
                method,
                request,
                response,
                HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE
            );
            if (!handled) {
                responseString(
                    response,
                    "content type " + request.getContentType() +
                        " not supported"
                );
            }
            return;
        }
        boolean acceptableRequest = false;
        boolean syncResponse = true;
        String uriTemplate = requestHandler.getRequestURI();
        RequestArguments arguments = newRequestArguments(method, uriTemplate, request, response);
        try {
            acceptableRequest = preHandleRequest(arguments, requestHandler);
            if (acceptableRequest) {
                if (request instanceof DeferredMultipartHttpServletRequest) {
                    ((DeferredMultipartHttpServletRequest) request).allowContentAccess();
                } else if (request instanceof DeferredFormHttpServletRequest) {
                    ((DeferredFormHttpServletRequest) request).allowContentAccess();
                }
                if (requestHandler.isAsync()) {
                    syncResponse = false;
                    AsyncContext asyncContext = request.startAsync(request, response);
                    if (asyncDefaultTimeout > 0) {
                        asyncContext.setTimeout(asyncDefaultTimeout);
                    }
                    asyncContext.addListener(newAsyncListener(arguments, requestHandler));
                    requestHandler.handle(arguments);
                } else if (isNonBlockingBodyReadable(request, arguments)) {
                    syncResponse = false;
                    readBodyNonBlocking(method, arguments, requestHandler);
                } else {
                    handleSyncRequest(request, response, arguments, requestHandler);
                }
            } else {
                handleError(method, request, response, HttpServletResponse.SC_NOT_ACCEPTABLE);
            }
        } catch (Exception e) {
            handleException(method, arguments, e);
        } finally {
            if (syncResponse) {
                if (acceptableRequest) {
                    postHandleRequest(arguments, requestHandler);
                }
                arguments.release();
            }
        }
    }

    protected void handleSyncRequest(
        HttpServletRequest request,
        HttpServletResponse response,
        RequestArguments arguments,
        RequestHandler requestHandler
    ) throws Exception {
        Object responseData = requestHandler.handle(arguments);
        String responseContentType = requestHandler.getResponseContentType();
        if (responseContentType != null) {
            response.setContentType(responseContentType);
        }
        if (responseData != null) {
            handleResponseData(request, response, responseData);
        } else {
            response.setStatus(HttpServletResponse.SC_OK);
        }
    }

    protected boolean isNonBlockingBodyReadable(
        HttpServletRequest request,
        RequestArguments arguments
    ) {
        if (!isBodyBufferable(request, arguments)) {
            return false;
        }
        String contentType = ContentTypes.getContentType(request.getContentType());
        if (contentType == null) {
            return true;
        }
        return !ContentTypes.MULTIPART_FORM_DATA.equalsIgnoreCase(
            contentType.trim()
        );
    }

    protected boolean isBodyBufferable(
        HttpServletRequest request,
        RequestArguments arguments
    ) {
        return requestBodyNonBlockingRead
            && arguments instanceof SimpleRequestArguments
            && request.isAsyncSupported()
            && hasRequestBody(request);
    }

    private static boolean hasRequestBody(HttpServletRequest request) {
        long contentLength = request.getContentLengthLong();
        if (contentLength > 0) {
            return true;
        }
        if (contentLength == 0) {
            return false;
        }
        String transferEncoding = request.getHeader(TRANSFER_ENCODING_HEADER);
        return transferEncoding != null
            && transferEncoding.toLowerCase(Locale.ROOT).contains(CHUNKED);
    }

    protected void readBodyNonBlocking(
        HttpMethod method,
        RequestArguments arguments,
        RequestHandler requestHandler
    ) throws IOException {
        HttpServletRequest request = arguments.getRequest();
        HttpServletResponse response = arguments.getResponse();
        AsyncContext asyncContext = request.startAsync(request, response);
        asyncContext.setTimeout(0);
        asyncContext.addListener(newAsyncListener(arguments, requestHandler));
        try {
            new NonBlockingRequestBodyReader(
                asyncContext,
                request.getInputStream(),
                requestBodyTimeout,
                requestBodyTimeoutScheduler,
                new NonBlockingRequestBodyReader.Callback() {
                    @Override
                    public void onBodyRead(byte[] body) {
                        handleRequestWithBody(method, arguments, requestHandler, body);
                    }

                    @Override
                    public void onBodyReadFailed(int statusCode, Throwable e) {
                        logger.info(
                            "read request body of uri: {} failed, status: {}",
                            request.getRequestURI(),
                            statusCode,
                            e
                        );
                        if (!response.isCommitted()) {
                            handleError(method, request, response, statusCode);
                        }
                    }
                }
            ).start();
        } catch (Exception e) {
            try {
                handleException(method, arguments, e);
            } finally {
                asyncContext.complete();
            }
        }
    }

    protected void handleRequestWithBody(
        HttpMethod method,
        RequestArguments arguments,
        RequestHandler requestHandler,
        byte[] body
    ) {
        HttpServletRequest request = newBufferedBodyRequest(
            arguments.getRequest(),
            body
        );
        ((SimpleRequestArguments) arguments).setRequest(request);
        try {
            handleSyncRequest(
                request,
                arguments.getResponse(),
                arguments,
                requestHandler
            );
        } catch (Exception e) {
            handleException(method, arguments, e);
        }
    }

    protected HttpServletRequest newBufferedBodyRequest(
        HttpServletRequest request,
        byte[] body
    ) {
        return new BufferedBodyHttpServletRequest(request, body);
    }

    protected ScheduledExecutorService newRequestBodyTimeoutScheduler() {
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(
            1,
            HttpThreadFactory.builder()
                .poolName("request-body-timeout")
                .daemon(true)
                .build()
        );
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }

    @Override
    public void destroy() {
        if (requestBodyTimeoutScheduler != null) {
            requestBodyTimeoutScheduler.shutdownNow();
        }
        super.destroy();
    }

    protected boolean isAcceptableContentType(
        HttpServletRequest request,
        RequestHandler requestHandler
    ) {
        Set<String> accept = requestHandler.getAccept();
        if (EzyCollections.isEmpty(accept)) {
            return !requireMultipartAccept
                || !(request instanceof DeferredMultipartHttpServletRequest);
        }
        String contentType = ContentTypes
            .getContentType(request.getContentType());
        if (contentType == null) {
            return false;
        }
        String trimmedContentType = contentType.trim();
        return accept.contains(
            trimmedContentType.toLowerCase(Locale.ROOT)
        );
    }

    protected AsyncListener newAsyncListener(
        RequestArguments arguments,
        RequestHandler requestHandler
    ) {
        return (AsyncCallback) event -> {
            try {
                try {
                    postHandleRequest(arguments, requestHandler);
                } finally {
                    watchResponse(
                        arguments.getMethod(),
                        arguments.getRequest(),
                        arguments.getResponse()
                    );
                }
            } catch (Exception e) {
                logger.warn(
                    "AsyncCallback.onComplete on uri: {} error",
                    arguments.getRequest().getRequestURI(),
                    e
                );
            } finally {
                arguments.release();
            }
        };
    }

    protected boolean handleError(
        HttpMethod method,
        HttpServletRequest request,
        HttpServletResponse response,
        int errorStatusCode
    ) {
        return handleError(method, request, response, errorStatusCode, null);
    }

    protected boolean handleError(
        HttpMethod method,
        HttpServletRequest request,
        HttpServletResponse response,
        int errorStatusCode,
        Exception exception
    ) {
        if (exception != null) {
            logger.warn("handle request uri: {} error", request.getRequestURI(), exception);
        }
        if (unhandledErrorHandler != null) {
            Object data = unhandledErrorHandler.handleError(
                method,
                request,
                response,
                errorStatusCode,
                exception
            );
            if (data == null) {
                response.setStatus(errorStatusCode);
                return false;
            }
            try {
                handleResponseData(request, response, data);
            } catch (Exception e) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                logger.warn(
                    "handle error: {} with uri: {} failed", errorStatusCode,
                    request.getRequestURI(),
                    e
                );
            }
            return true;
        } else {
            response.setStatus(errorStatusCode);
            return false;
        }
    }

    protected void handleException(
        HttpMethod method,
        RequestArguments arguments,
        Exception e
    ) {
        UncaughtExceptionHandler handler = getUncaughtExceptionHandler(e.getClass());
        HttpServletRequest request = arguments.getRequest();
        HttpServletResponse response = arguments.getResponse();
        Exception exception = e;
        if (handler != null) {
            try {
                Object result = handler.handleException(arguments, e);
                if (result != null) {
                    String responseContentType = handler.getResponseContentType();
                    if (responseContentType != null) {
                        response.setContentType(responseContentType);
                    }
                    handleResponseData(request, response, result);
                } else {
                    handleError(method, request, response, HttpServletResponse.SC_BAD_REQUEST);
                }
                exception = null;
            } catch (Exception ex) {
                exception = ex;
            }
        }
        if (exception != null) {
            handleError(
                method,
                request,
                response,
                HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                exception
            );
        }
    }

    protected UncaughtExceptionHandler getUncaughtExceptionHandler(Class<?> exceptionClass) {
        for (Class<?> exc : handledExceptionClasses) {
            if (exc.isAssignableFrom(exceptionClass)) {
                return uncaughtExceptionHandlers.get(exc);
            }
        }
        return null;
    }

    protected boolean preHandleRequest(
        RequestArguments arguments,
        RequestHandler requestHandler
    ) throws Exception {
        Method handler = requestHandler.getHandlerMethod();
        for (RequestInterceptor interceptor : interceptorManager.getRequestInterceptors()) {
            boolean passed = interceptor.preHandle(arguments, handler);
            if (!passed) {
                return false;
            }
        }
        return true;
    }

    protected void postHandleRequest(
        RequestArguments arguments,
        RequestHandler requestHandler
    ) {
        Method handler = requestHandler.getHandlerMethod();
        for (RequestInterceptor interceptor : interceptorManager.getRequestInterceptors()) {
            interceptor.postHandle(arguments, handler);
        }
    }

    protected void handleResponseData(
        HttpServletRequest request,
        HttpServletResponse response,
        Object data
    ) throws Exception {
        Object body = data;
        if (data instanceof ResponseEntity) {
            ResponseEntity entity = (ResponseEntity) body;
            body = entity.getBody();
            response.setStatus(entity.getStatus());
            MultiValueMap headers = entity.getHeaders();
            if (headers != null) {
                Map<String, String> encodedHeaders = headers.toMap();
                for (Entry<String, String> entry : encodedHeaders.entrySet()) {
                    response.addHeader(entry.getKey(), entry.getValue());
                }
            }
        } else if (data instanceof Redirect) {
            Redirect redirect = (Redirect) data;
            for (Cookie cookie : redirect.getCookies()) {
                response.addCookie(cookie);
            }
            for (Entry<String, String> e : redirect.getHeaders().entrySet()) {
                response.addHeader(e.getKey(), e.getValue());
            }
            Map<String, Object> attributes = redirect.getAttributes();
            if (attributes != null) {
                String attributesValue = objectMapper.writeValueAsString(attributes);
                response.addHeader(
                    SET_COOKIE_HEADER,
                    redirectionAttributesCookieCodec.toSetCookieHeader(
                        attributesValue,
                        request.isSecure()
                    )
                );
            }
            response.sendRedirect(redirect.getUri() + redirect.getQueryString());
            return;
        } else if (data instanceof View) {
            if (viewContext == null) {
                throw new IllegalStateException(
                    "viewContext is null, " +
                        "you must add ezyhttp-server-thymeleaf to your dependencies" +
                        " or create viewContext by yourself"
                );
            }
            View view = (View) data;
            for (Cookie cookie : view.getCookies()) {
                response.addCookie(cookie);
            }
            for (Entry<String, String> e : view.getHeaders().entrySet()) {
                response.addHeader(e.getKey(), e.getValue());
            }
            response.setContentType(view.getContentType());
            viewContext.render(getServletContext(), request, response, view);
            return;
        } else {
            response.setStatus(HttpServletResponse.SC_OK);
        }
        if (body != null) {
            responseBody(response, body);
        }
    }

    protected void responseBody(
        HttpServletResponse response,
        Object data
    ) throws IOException {
        String contentType = response.getContentType();
        BodySerializer bodySerializer = dataConverters.getBodySerializer(contentType);
        byte[] bytes = bodySerializer.serialize(data);
        responseBytes(response, bytes);
    }

    protected void responseString(
        HttpServletResponse response,
        String str
    ) throws IOException {
        byte[] bytes = EzyStrings.getUtfBytes(str);
        response.setContentType(TEXT_PLAIN_UTF8_CONTENT_TYPE);
        response.setHeader(CONTENT_TYPE_OPTIONS_HEADER, NOSNIFF);
        responseBytes(response, bytes);
    }

    protected void responseBytes(
        HttpServletResponse response,
        byte[] bytes
    ) throws IOException {
        response.setContentLength(bytes.length);
        ServletOutputStream outputStream = response.getOutputStream();
        outputStream.write(bytes);
    }

    protected RequestArguments newRequestArguments(
        HttpMethod method,
        String uriTemplate,
        HttpServletRequest request,
        HttpServletResponse response
    ) {
        SimpleRequestArguments arguments = new SimpleRequestArguments();
        arguments.setDebug(debug);
        arguments.setMethod(method);
        arguments.setRequest(request);
        arguments.setResponse(response);
        arguments.setUriTemplate(uriTemplate);
        arguments.setCookies(request.getCookies());
        arguments.setObjectMapper(objectMapper);
        arguments.setRedirectionAttributesCookieCodec(
            redirectionAttributesCookieCodec
        );
        arguments.setRedirectionAttributesFromCookie();
        return arguments;
    }

    protected void addDefaultExceptionHandlers() {
        exceptionHandlerManager.addUncaughtExceptionHandler(
            DeserializeValueException.class,
            (args, e) -> {
                DeserializeValueException deException = (DeserializeValueException) e;
                Map<String, String> errorData = new HashMap<>();
                errorData.put(deException.getValueName(), "invalid");
                errorData.put("exception", e.getClass().getName());
                return ResponseEntity.create(StatusCodes.BAD_REQUEST, errorData);
            });
        exceptionHandlerManager.addUncaughtExceptionHandler(
            HttpRequestException.class,
            (args, e) -> {
                HttpRequestException requestException = (HttpRequestException) e;
                int errorStatus = requestException.getCode();
                Object errorData = requestException.getData();
                if (errorData == null) {
                    errorData = Collections.emptyMap();
                }
                return ResponseEntity.create(errorStatus, errorData);
            });
    }
}
