package com.tvd12.ezyhttp.server.tomcat;

import com.tvd12.ezyfox.annotation.EzyProperty;
import com.tvd12.ezyfox.bean.annotation.EzyAutoBind;
import com.tvd12.ezyfox.util.EzyLoggable;
import com.tvd12.ezyfox.util.EzyStoppable;
import com.tvd12.ezyhttp.core.concurrent.HttpThreadFactory;
import com.tvd12.ezyhttp.core.util.FileSizes;
import com.tvd12.ezyhttp.server.core.ApplicationEntry;
import com.tvd12.ezyhttp.server.core.annotation.ApplicationBootstrap;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import lombok.AccessLevel;
import lombok.Setter;
import org.apache.catalina.Context;
import org.apache.catalina.Server;
import org.apache.catalina.Wrapper;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.filters.CorsFilter;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.valves.RemoteIpValve;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;

import javax.servlet.MultipartConfigElement;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.ThreadFactory;

import static com.tvd12.ezyfox.io.EzyStrings.isNotBlank;
import static com.tvd12.ezyfox.util.EzyProcessor.processWithLogException;
import static com.tvd12.ezyhttp.core.constant.Constants.HTTPS_PORT;
import static com.tvd12.ezyhttp.core.constant.Constants.HTTP_PORT;

@Setter
@ApplicationBootstrap
public class TomcatApplicationBootstrap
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

    @EzyProperty("server.context.path")
    protected String contextPath;

    @EzyProperty("server.max_request_body_size")
    protected String maxRequestBodySize = "2MB";

    @EzyProperty("server.request_body_timeout")
    protected long requestBodyTimeout = 120 * 1000;

    @EzyProperty("server.request_body_idle_timeout")
    protected int requestBodyIdleTimeout = 30 * 1000;

    @EzyProperty("server.min_request_data_rate")
    protected long minRequestDataRate;

    @EzyProperty("server.max_request_header_size")
    protected String maxRequestHeaderSize = "32KB";

    @EzyProperty("server.max_request_header_count")
    protected int maxRequestHeaderCount = 100;

    @EzyProperty("server.max_request_parameter_count")
    protected int maxRequestParameterCount = 1000;

    @EzyProperty("server.max_cookie_count")
    protected int maxCookieCount = 200;

    @EzyProperty("server.multipart.location")
    protected String multipartLocation =
        System.getProperty("java.io.tmpdir");

    @EzyProperty("server.multipart.file_size_threshold")
    protected String multipartFileSizeThreshold = "256KB";

    @EzyProperty("server.multipart.max_file_size")
    protected String multipartMaxFileSize = "5MB";

    @EzyProperty("server.multipart.max_request_size")
    protected String multipartMaxRequestSize = "5MB";

    @EzyProperty("server.multipart.max_part_count")
    protected int multipartMaxPartCount = 50;

    @EzyProperty("server.multipart.max_part_header_size")
    protected String multipartMaxPartHeaderSize = "2KB";

    @EzyProperty("server.compression.enable")
    protected boolean compressionEnable = true;

    @EzyProperty("server.compression.min_size")
    protected String compressionMinSize = "32B";

    @EzyProperty("server.cookie.same_site")
    protected String cookieSameSite = "Lax";

    @EzyProperty("cors.enable")
    protected boolean corsEnable;

    @EzyProperty("cors.allowed_origins")
    protected String allowedOrigins = "*";

    @EzyProperty("cors.allowed_headers")
    protected String allowedHeaders = "*";

    @EzyProperty("management.enable")
    protected boolean managementEnable = true;

    @EzyProperty("management.host")
    protected String managementHost = "0.0.0.0";

    @EzyProperty("management.port")
    protected int managementPort = 18080;

    @EzyAutoBind
    protected ComponentManager componentManager;

    @Setter(AccessLevel.NONE)
    protected Tomcat tomcat;

    @Setter(AccessLevel.NONE)
    protected Tomcat managementTomcat;

    protected final ThreadFactory startTomcatThreadFactory =
        HttpThreadFactory.create("start-tomcat");

    @Override
    public void start() throws Exception {
        tomcat = newTomcat(host, port, true);
        if (managementEnable) {
            managementTomcat = newTomcat(managementHost, managementPort, false);
        }
        startTomcat(tomcat);
        logger.info("http server started on: {}:{}", host, port);
        if (managementEnable) {
            startTomcat(managementTomcat);
            logger.info("management started on: {}:{}", managementHost, managementPort);
        }
    }

    @SuppressWarnings("MethodLength")
    protected Tomcat newTomcat(
        String host,
        int port,
        boolean normalServer
    ) throws Exception {
        Tomcat answer = new Tomcat();
        answer.setHostname(host);
        answer.setPort(port);
        String actualContextPath = new File(
            contextPath != null
                ? contextPath
                : System.getProperty("java.io.tmpdir")
        ).getAbsolutePath();
        Context context = answer.addContext(
            "",
            actualContextPath
        );
        context.setSessionTimeout(idleTimeout);
        if (isNotBlank(cookieSameSite)) {
            Rfc6265CookieProcessor cookieProcessor = new Rfc6265CookieProcessor();
            cookieProcessor.setSameSiteCookies(cookieSameSite.trim());
            context.setCookieProcessor(cookieProcessor);
        }
        TomcatBlockingServlet blockingServlet =
            new TomcatBlockingServlet(componentManager);
        blockingServlet.setMaxRequestParameterCount(maxRequestParameterCount);
        Wrapper wrapper = answer.addServlet(
            "",
            "Servlet",
            blockingServlet
        );
        wrapper.setAsyncSupported(true);
        String actualMultipartLocation = multipartLocation != null
            ? multipartLocation
            : "tmp";
        Path multipartPath = actualMultipartLocation.startsWith("/")
            ? Paths.get(actualMultipartLocation)
            : Paths.get(actualContextPath, actualMultipartLocation);
        if (!Files.exists(multipartPath)) {
            Files.createDirectories(multipartPath);
        }
        wrapper.setMultipartConfigElement(
            new MultipartConfigElement(
                multipartPath.toString(),
                FileSizes.toByteSize(multipartMaxFileSize),
                (int) FileSizes.toByteSize(multipartMaxRequestSize),
                (int) FileSizes.toByteSize(multipartFileSizeThreshold)
            )
        );
        context.addServletMappingDecoded("/*", "Servlet");
        setProtocolHeader(context);
        if (corsEnable) {
            addCorsFilter(context);
        }
        addRequestBodySizeLimitFilter(context);
        Connector connector = answer.getConnector();
        connector.setProperty(
            "minSpareThreads",
            String.valueOf(normalServer ? minThreads : 1)
        );
        connector.setProperty("maxThreads", String.valueOf(maxThreads));
        connector.setProperty("connectionTimeout", String.valueOf(idleTimeout));
        connector.setProperty("keepAliveTimeout", String.valueOf(idleTimeout));
        if (requestBodyIdleTimeout > 0) {
            connector.setProperty("disableUploadTimeout", "false");
            connector.setProperty(
                "connectionUploadTimeout",
                String.valueOf(requestBodyIdleTimeout)
            );
        }
        connector.setProperty(
            "maxPostSize",
            String.valueOf(FileSizes.toByteSize(maxRequestBodySize))
        );
        connector.setProperty(
            "maxSwallowSize",
            String.valueOf(FileSizes.toByteSize(maxRequestBodySize))
        );
        connector.setProperty(
            "maxHttpHeaderSize",
            String.valueOf(FileSizes.toByteSize(maxRequestHeaderSize))
        );
        connector.setProperty(
            "maxHeaderCount",
            String.valueOf(maxRequestHeaderCount)
        );
        connector.setMaxParameterCount(maxRequestParameterCount);
        connector.setMaxCookieCount(maxCookieCount);
        connector.setMaxPartCount(multipartMaxPartCount);
        connector.setMaxPartHeaderSize(
            (int) FileSizes.toByteSize(multipartMaxPartHeaderSize)
        );
        if (compressionEnable) {
            connector.setProperty("compression", "on");
            connector.setProperty(
                "compressionMinSize",
                String.valueOf(FileSizes.toByteSize(compressionMinSize))
            );
        }
        return answer;
    }

    private void setProtocolHeader(Context context) {
        RemoteIpValve remoteIpValve = new RemoteIpValve();
        remoteIpValve.setProtocolHeader("X-Forwarded-Proto");
        remoteIpValve.setHttpServerPort(HTTP_PORT);
        remoteIpValve.setHttpsServerPort(HTTPS_PORT);
        context.getPipeline().addValve(remoteIpValve);
    }

    protected void addCorsFilter(Context context) {
        FilterDef filterDef = new FilterDef();
        filterDef.setFilterName("cross-origin");
        filterDef.setFilterClass(CorsFilter.class.getName());
        filterDef.addInitParameter(
            CorsFilter.PARAM_CORS_ALLOWED_ORIGINS,
            allowedOrigins
        );
        filterDef.addInitParameter(
            CorsFilter.PARAM_CORS_ALLOWED_HEADERS,
            allowedHeaders
        );
        context.addFilterDef(filterDef);

        FilterMap filterMap = new FilterMap();
        filterMap.setFilterName("cross-origin");
        filterMap.addURLPattern("/*");
        context.addFilterMap(filterMap);
    }

    protected void addRequestBodySizeLimitFilter(Context context) {
        FilterDef filterDef = new FilterDef();
        filterDef.setFilterName("request-body-size-limit");
        filterDef.setFilter(
            new RequestBodySizeLimitFilter(
                FileSizes.toByteSize(maxRequestBodySize),
                FileSizes.toByteSize(multipartMaxRequestSize),
                requestBodyTimeout,
                minRequestDataRate
            )
        );
        context.addFilterDef(filterDef);

        FilterMap filterMap = new FilterMap();
        filterMap.setFilterName("request-body-size-limit");
        filterMap.addURLPattern("/*");
        context.addFilterMap(filterMap);
    }

    protected void startTomcat(Tomcat tomcatToStart) throws Exception {
        tomcatToStart.start();
        Server server = tomcatToStart.getServer();
        startTomcatThreadFactory.newThread(server::await).start();
    }

    @Override
    public void stop() {
        if (tomcat != null) {
            processWithLogException(tomcat::stop);
            processWithLogException(tomcat::destroy);
        }
        if (managementTomcat != null) {
            processWithLogException(managementTomcat::stop);
            processWithLogException(managementTomcat::destroy);
        }
    }
}
