package com.tvd12.ezyhttp.server.core.manager;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tvd12.ezyfox.util.EzyDestroyable;
import com.tvd12.ezyhttp.core.codec.DataConverters;
import com.tvd12.ezyhttp.core.json.ObjectMapperBuilder;
import com.tvd12.ezyhttp.server.core.handler.RequestResponseWatcher;
import com.tvd12.ezyhttp.server.core.handler.UnhandledErrorHandler;
import com.tvd12.ezyhttp.server.core.request.RedirectionAttributesCookieCodec;
import com.tvd12.ezyhttp.server.core.view.ViewContext;

import lombok.Getter;
import lombok.Setter;

@Getter
public final class ComponentManager implements EzyDestroyable {

    @Setter
    private boolean debug;
    @Setter
    private int serverPort;
    @Setter
    private int managementPort;
    @Setter
    private boolean exposeManagementURIs;
    @Setter
    private boolean requireMultipartAccept;
    @Setter
    private boolean secureCookieEnable = true;
    @Setter
    private int asyncDefaultTimeout;
    @Setter
    private int requestBodyTimeout = DEFAULT_REQUEST_BODY_TIMEOUT;
    @Setter
    private boolean requestBodyNonBlockingRead = true;
    @Setter
    private ViewContext viewContext;
    @Setter
    private RedirectionAttributesCookieCodec redirectionAttributesCookieCodec;
    private final ObjectMapper objectMapper;
    private final DataConverters dataConverters;
    private UnhandledErrorHandler unhandledErrorHandler;
    private final ControllerManager controllerManager;
    private final InterceptorManager interceptorManager;
    private final RequestHandlerManager requestHandlerManager;
    private final ExceptionHandlerManager exceptionHandlerManager;
    private final List<RequestResponseWatcher> requestResponseWatchers;

    public static final int DEFAULT_REQUEST_BODY_TIMEOUT = 120 * 1000;

    public ComponentManager() {
        this.objectMapper = new ObjectMapperBuilder().build();
        this.dataConverters = new DataConverters(objectMapper);
        this.requestResponseWatchers = new ArrayList<>();
        this.controllerManager = new ControllerManager();
        this.interceptorManager = new InterceptorManager();
        this.requestHandlerManager = new RequestHandlerManager();
        this.exceptionHandlerManager = new ExceptionHandlerManager();
        this.redirectionAttributesCookieCodec =
            RedirectionAttributesCookieCodec.getDefault();
    }

    public void setUnhandledErrorHandler(List<UnhandledErrorHandler> handlers) {
        if (!handlers.isEmpty()) {
            this.unhandledErrorHandler = handlers.get(0);
        }
    }

    public void addRequestResponseWatchers(List<RequestResponseWatcher> watchers) {
        this.requestResponseWatchers.addAll(watchers);
    }

    @Override
    public void destroy() {
        this.viewContext = null;
        this.exposeManagementURIs = false;
        this.requireMultipartAccept = false;
        this.secureCookieEnable = true;
        this.unhandledErrorHandler = null;
        this.dataConverters.destroy();
        this.controllerManager.destroy();
        this.interceptorManager.destroy();
        this.requestHandlerManager.destroy();
        this.exceptionHandlerManager.destroy();
        this.requestResponseWatchers.clear();
    }
}
