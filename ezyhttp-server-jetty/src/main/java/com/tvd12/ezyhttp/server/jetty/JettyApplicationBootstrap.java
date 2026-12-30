package com.tvd12.ezyhttp.server.jetty;

import com.tvd12.ezyfox.annotation.EzyProperty;
import com.tvd12.ezyfox.bean.annotation.EzyAutoBind;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyfox.util.EzyStoppable;
import com.tvd12.ezyhttp.core.util.FileSizes;
import com.tvd12.ezyhttp.server.core.ApplicationEntry;
import com.tvd12.ezyhttp.server.core.annotation.ApplicationBootstrap;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import lombok.AccessLevel;
import lombok.Setter;
import org.eclipse.jetty.http.HttpCookie;
import org.eclipse.jetty.server.*;
import org.eclipse.jetty.server.handler.ContextHandler;
import org.eclipse.jetty.server.handler.gzip.GzipHandler;
import org.eclipse.jetty.servlet.FilterHolder;
import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;
import org.eclipse.jetty.servlets.CrossOriginFilter;
import org.eclipse.jetty.util.thread.QueuedThreadPool;

import javax.servlet.DispatcherType;
import javax.servlet.MultipartConfigElement;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static com.tvd12.ezyfox.io.EzyStrings.isNotBlank;
import static com.tvd12.ezyfox.io.EzyStrings.isNotEmpty;
import static com.tvd12.ezyfox.util.EzyProcessor.processWithLogException;

@Setter
@ApplicationBootstrap
public class JettyApplicationBootstrap
    extends EzyLoggable
    implements ApplicationEntry, EzyStoppable {

    @EzyProperty("server.port")
    protected int port = 8080;

    @EzyProperty("server.host")
    protected String host = "0.0.0.0";

    @EzyProperty("server.max_threads")
    protected int maxThreads = 16;

    @EzyProperty("server.min_threads")
    protected int minThreads = 4;

    @EzyProperty("server.idle_timeout")
    protected int idleTimeout = 150 * 1000;

    @EzyProperty("server.max_request_body_size")
    protected String maxRequestBodySize = "2MB";

    @EzyProperty("server.request_body_timeout")
    protected long requestBodyTimeout = 120 * 1000;

    @EzyProperty("server.request_idle_timeout")
    protected long requestIdleTimeout;

    @EzyProperty("server.min_request_data_rate")
    protected long minRequestDataRate;

    @EzyProperty("server.max_request_header_size")
    protected String maxRequestHeaderSize = "32KB";

    @EzyProperty("server.max_request_parameter_count")
    protected int maxRequestParameterCount = Integer.getInteger(
        ContextHandler.MAX_FORM_KEYS_KEY,
        ContextHandler.DEFAULT_MAX_FORM_KEYS
    );

    @EzyProperty("server.multipart.location")
    protected String multipartLocation =
        System.getProperty("java.io.tmpdir");

    @EzyProperty("server.multipart.file_size_threshold")
    protected String multipartFileSizeThreshold = "256KB";

    @EzyProperty("server.multipart.max_file_size")
    protected String multipartMaxFileSize = "5MB";

    @EzyProperty("server.multipart.max_request_size")
    protected String multipartMaxRequestSize = "5MB";

    @EzyProperty("server.compression.enable")
    protected boolean compressionEnable = true;

    @EzyProperty("server.compression.min_size")
    protected String compressionMinSize;

    @EzyProperty("server.compression.included_methods")
    protected String[] compressionIncludedMethods;

    @EzyProperty("server.compression.excluded_methods")
    protected String[] compressionExcludedMethods;

    @EzyProperty("server.compression.included_mime_types")
    protected String[] compressionIncludedMimeTypes;

    @EzyProperty("server.compression.excluded_mime_types")
    protected String[] compressionExcludedMimeTypes;

    @EzyProperty("server.forwarded.enable")
    protected boolean forwardedEnable = true;

    @EzyProperty("server.forwarded.trusted_proxies")
    protected String forwardedTrustedProxies;

    @EzyProperty("server.cookie.same_site")
    protected String cookieSameSite = "Lax";

    @EzyProperty("cors.enable")
    protected boolean corsEnable;

    @EzyProperty("cors.allowed_origins")
    protected String allowedOrigins = "*";

    @EzyProperty("cors.allow_credentials")
    protected Boolean corsAllowCredentials;

    @EzyProperty("cors.allowed_headers")
    protected String allowedHeaders = "*";

    @EzyProperty("management.enable")
    protected boolean managementEnable;

    @EzyProperty("management.host")
    protected String managementHost = "0.0.0.0";

    @EzyProperty("management.port")
    protected int managementPort = 18080;

    @EzyAutoBind
    protected ComponentManager componentManager;

    @Setter(AccessLevel.NONE)
    protected Server server;

    private static final String CORS_ALLOWED_METHODS =
        "GET,HEAD,POST,PUT,DELETE,PATCH,OPTIONS";

    @Override
    public void start() throws Exception {
        QueuedThreadPool threadPool = new QueuedThreadPool(
            maxThreads,
            minThreads,
            idleTimeout
        );
        server = new Server(threadPool);
        List<Connector> connectors = createConnectors();
        server.setConnectors(connectors.toArray(new Connector[0]));
        Handler servletHandler = newRequestBodySizeLimitHandler(
            newServletHandler()
        );
        if (compressionEnable) {
            GzipHandler gzipHandler = newGzipHandler();
            gzipHandler.setHandler(servletHandler);
            servletHandler = gzipHandler;
        }
        server.setHandler(servletHandler);
        server.start();
        logger.info("http server started on: {}:{}", host, port);
        if (managementEnable) {
            logger.info(
                "management started on: {}:{}",
                managementHost,
                managementPort
            );
        }
    }

    private List<Connector> createConnectors() {
        HttpConfiguration httpConfig = newHttpConfiguration();
        if (forwardedEnable) {
            httpConfig.addCustomizer(
                new TrustedProxyForwardedRequestCustomizer(
                    forwardedTrustedProxies
                )
            );
        }
        ServerConnector connector = new ServerConnector(
            server,
            new HttpConnectionFactory(httpConfig)
        );
        connector.setHost(host);
        connector.setPort(port);
        List<Connector> connectors = new ArrayList<>();
        connectors.add(connector);
        if (managementEnable) {
            ServerConnector managementConnector = new ServerConnector(
                server,
                new HttpConnectionFactory(newHttpConfiguration())
            );
            managementConnector.setHost(managementHost);
            managementConnector.setPort(managementPort);
            connectors.add(managementConnector);
        }
        return connectors;
    }

    protected HttpConfiguration newHttpConfiguration() {
        HttpConfiguration httpConfig = new HttpConfiguration();
        httpConfig.setSendServerVersion(false);
        httpConfig.setRelativeRedirectAllowed(true);
        httpConfig.setRequestHeaderSize(
            (int) FileSizes.toByteSize(maxRequestHeaderSize)
        );
        if (minRequestDataRate > 0) {
            httpConfig.setMinRequestDataRate(minRequestDataRate);
        }
        if (requestIdleTimeout > 0) {
            httpConfig.setIdleTimeout(requestIdleTimeout);
        }
        return httpConfig;
    }

    protected ServletContextHandler newServletHandler() {
        ServletContextHandler servletHandler = new ServletContextHandler();
        if (isNotBlank(cookieSameSite)) {
            servletHandler.setAttribute(
                HttpCookie.SAME_SITE_DEFAULT_ATTRIBUTE,
                cookieSameSite.trim()
            );
        }
        JettyBlockingServlet blockingServlet =
            new JettyBlockingServlet(componentManager);
        blockingServlet.setMaxRequestParameterCount(maxRequestParameterCount);
        ServletHolder servletHolder = new ServletHolder(blockingServlet);
        servletHandler.addServlet(servletHolder, "/*");
        servletHolder
            .getRegistration()
            .setMultipartConfig(
                new MultipartConfigElement(
                    multipartLocation,
                    FileSizes.toByteSize(multipartMaxFileSize),
                    (int) FileSizes.toByteSize(multipartMaxRequestSize),
                    (int) FileSizes.toByteSize(multipartFileSizeThreshold)
                )
            );
        servletHandler.setMaxFormContentSize(
            (int) FileSizes.toByteSize(maxRequestBodySize)
        );
        servletHandler.setMaxFormKeys(maxRequestParameterCount);
        logger.info("cors.enable = {}", corsEnable);
        if (corsEnable) {
            addFilter(servletHandler, newCrossOriginFilter());
        }
        return servletHandler;
    }

    protected Handler newRequestBodySizeLimitHandler(Handler handler) {
        RequestBodySizeLimitHandler sizeLimitHandler =
            new RequestBodySizeLimitHandler(
                FileSizes.toByteSize(maxRequestBodySize),
                FileSizes.toByteSize(multipartMaxRequestSize),
                requestBodyTimeout
            );
        sizeLimitHandler.setHandler(handler);
        return sizeLimitHandler;
    }

    protected GzipHandler newGzipHandler() {
        GzipHandler gzipHandler = new GzipHandler();
        if (isNotEmpty(compressionMinSize)) {
            gzipHandler.setMinGzipSize(
                (int) FileSizes.toByteSize(compressionMinSize)
            );
        }
        if (compressionIncludedMethods != null) {
            gzipHandler.setIncludedMethods(compressionIncludedMethods);
        }
        if (compressionExcludedMethods != null) {
            gzipHandler.setExcludedMethods(compressionExcludedMethods);
        }
        if (compressionIncludedMimeTypes != null) {
            gzipHandler.setIncludedMimeTypes(compressionIncludedMimeTypes);
        }
        if (compressionExcludedMimeTypes != null) {
            gzipHandler.setExcludedMimeTypes(compressionExcludedMimeTypes);
        }
        return gzipHandler;
    }

    protected void addFilter(
        ServletContextHandler servletHandler,
        FilterHolder filter
    ) {
        servletHandler.addFilter(
            filter,
            "/*",
            EnumSet.of(DispatcherType.REQUEST)
        );
    }

    protected FilterHolder newCrossOriginFilter() {
        FilterHolder filter = new FilterHolder();
        filter.setName("cross-origin");
        filter.setAsyncSupported(true);
        filter.setInitParameter(CrossOriginFilter.ALLOWED_ORIGINS_PARAM, allowedOrigins);
        filter.setInitParameter(
            CrossOriginFilter.ALLOWED_METHODS_PARAM,
            CORS_ALLOWED_METHODS
        );
        filter.setInitParameter(CrossOriginFilter.ALLOWED_HEADERS_PARAM, allowedHeaders);
        filter.setInitParameter(
            CrossOriginFilter.ALLOW_CREDENTIALS_PARAM,
            String.valueOf(isCorsAllowCredentials())
        );
        CrossOriginFilter corsFilter = new CrossOriginFilter();
        filter.setFilter(corsFilter);
        return filter;
    }

    protected boolean isCorsAllowCredentials() {
        boolean anyOriginAllowed = isAnyCorsOriginAllowed();
        if (corsAllowCredentials == null) {
            return !anyOriginAllowed;
        }
        if (corsAllowCredentials && anyOriginAllowed) {
            logger.warn(
                "cors.allow_credentials = true with cors.allowed_origins = *, " +
                    "any website can send credentialed requests and read the responses"
            );
        }
        return corsAllowCredentials;
    }

    private boolean isAnyCorsOriginAllowed() {
        if (allowedOrigins == null) {
            return true;
        }
        for (String origin : allowedOrigins.split(",")) {
            if ("*".equals(origin.trim())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void stop() {
        if (server != null) {
            processWithLogException(server::stop);
        }
    }
}
