package com.tvd12.ezyhttp.server.jetty.test.cors;

import com.tvd12.ezyhttp.server.core.ApplicationContext;
import com.tvd12.ezyhttp.server.core.ApplicationContextBuilder;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.jetty.JettyApplicationBootstrap;
import com.tvd12.test.assertion.Asserts;
import org.eclipse.jetty.servlet.FilterHolder;
import org.eclipse.jetty.servlets.CrossOriginFilter;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;

public class JettyCorsTest {

    private ApplicationContext anyOriginContext;
    private ApplicationContext allowedOriginContext;
    private JettyApplicationBootstrap anyOriginBootstrap;
    private JettyApplicationBootstrap allowedOriginBootstrap;
    private String anyOriginBaseUrl;
    private String allowedOriginBaseUrl;

    private static final String ALLOWED_ORIGIN = "https://app.example.com";
    private static final String EVIL_ORIGIN = "https://evil.example.com";
    private static final String ALLOW_CREDENTIALS =
        CrossOriginFilter.ALLOW_CREDENTIALS_PARAM;

    @BeforeClass
    public void setUp() throws Exception {
        int anyOriginPort = freePort();
        anyOriginBaseUrl = "http://127.0.0.1:" + anyOriginPort;
        anyOriginContext = newApplicationContext();
        anyOriginBootstrap = newBootstrap(anyOriginContext, anyOriginPort, "*");
        anyOriginBootstrap.start();

        int allowedOriginPort = freePort();
        allowedOriginBaseUrl = "http://127.0.0.1:" + allowedOriginPort;
        allowedOriginContext = newApplicationContext();
        allowedOriginBootstrap = newBootstrap(
            allowedOriginContext,
            allowedOriginPort,
            ALLOWED_ORIGIN
        );
        allowedOriginBootstrap.start();
    }

    @AfterClass
    public void tearDown() {
        if (anyOriginBootstrap != null) {
            anyOriginBootstrap.stop();
        }
        if (allowedOriginBootstrap != null) {
            allowedOriginBootstrap.stop();
        }
        if (anyOriginContext != null) {
            anyOriginContext.destroy();
        }
        if (allowedOriginContext != null) {
            allowedOriginContext.destroy();
        }
    }

    @Test
    public void anyOriginWithoutCredentialsTest() throws Exception {
        // given
        HttpURLConnection connection = get(anyOriginBaseUrl, EVIL_ORIGIN);

        // when
        String allowCredentials = connection.getHeaderField(
            "Access-Control-Allow-Credentials"
        );
        connection.disconnect();

        // then
        Asserts.assertNull(allowCredentials);
    }

    @Test
    public void allowedOriginWithCredentialsTest() throws Exception {
        // given
        HttpURLConnection connection = get(allowedOriginBaseUrl, ALLOWED_ORIGIN);

        // when
        String allowOrigin = connection.getHeaderField(
            "Access-Control-Allow-Origin"
        );
        String allowCredentials = connection.getHeaderField(
            "Access-Control-Allow-Credentials"
        );
        connection.disconnect();

        // then
        Asserts.assertEquals(allowOrigin, ALLOWED_ORIGIN);
        Asserts.assertEquals(allowCredentials, "true");
    }

    @Test
    public void notAllowedOriginTest() throws Exception {
        // given
        HttpURLConnection connection = get(allowedOriginBaseUrl, EVIL_ORIGIN);

        // when
        String allowOrigin = connection.getHeaderField(
            "Access-Control-Allow-Origin"
        );
        String allowCredentials = connection.getHeaderField(
            "Access-Control-Allow-Credentials"
        );
        connection.disconnect();

        // then
        Asserts.assertNull(allowOrigin);
        Asserts.assertNull(allowCredentials);
    }

    @Test
    public void allowCredentialsDefaultByOriginsTest() {
        Asserts.assertEquals(initParameter("*", null, ALLOW_CREDENTIALS), "false");
        Asserts.assertEquals(initParameter(null, null, ALLOW_CREDENTIALS), "false");
        Asserts.assertEquals(
            initParameter(ALLOWED_ORIGIN + ", *", null, ALLOW_CREDENTIALS),
            "false"
        );
        Asserts.assertEquals(
            initParameter(ALLOWED_ORIGIN, null, ALLOW_CREDENTIALS),
            "true"
        );
        Asserts.assertEquals(
            initParameter("https://*.example.com", null, ALLOW_CREDENTIALS),
            "true"
        );
    }

    @Test
    public void allowCredentialsExplicitTest() {
        Asserts.assertEquals(initParameter("*", true, ALLOW_CREDENTIALS), "true");
        Asserts.assertEquals(
            initParameter(ALLOWED_ORIGIN, false, ALLOW_CREDENTIALS),
            "false"
        );
    }

    @Test
    public void allowedMethodsTest() {
        // given
        String methods = initParameter(
            "*",
            null,
            CrossOriginFilter.ALLOWED_METHODS_PARAM
        );

        // when
        // then
        Asserts.assertEquals(methods, "GET,HEAD,POST,PUT,DELETE,PATCH,OPTIONS");
        Asserts.assertFalse(methods.contains("TRACE"));
        Asserts.assertFalse(methods.contains("CONNECT"));
    }

    @Test
    public void crossOriginFilterAsyncSupportedTest() {
        // given
        ExposedJettyApplicationBootstrap bootstrap =
            new ExposedJettyApplicationBootstrap();

        // when
        FilterHolder filter = bootstrap.newCrossOriginFilter();

        // then
        Asserts.assertTrue(filter.isAsyncSupported());
    }

    private static String initParameter(
        String allowedOrigins,
        Boolean allowCredentials,
        String name
    ) {
        ExposedJettyApplicationBootstrap bootstrap =
            new ExposedJettyApplicationBootstrap();
        bootstrap.setAllowedOrigins(allowedOrigins);
        bootstrap.setCorsAllowCredentials(allowCredentials);
        return bootstrap.newCrossOriginFilter().getInitParameter(name);
    }

    private static HttpURLConnection get(
        String baseUrl,
        String origin
    ) throws Exception {
        HttpURLConnection connection = (HttpURLConnection)
            new URL(baseUrl + "/cors/not-found").openConnection();
        connection.setRequestProperty("Origin", origin);
        connection.getResponseCode();
        return connection;
    }

    private ApplicationContext newApplicationContext() {
        return new ApplicationContextBuilder()
            .scan(getClass().getPackage().getName())
            .build();
    }

    private static JettyApplicationBootstrap newBootstrap(
        ApplicationContext applicationContext,
        int port,
        String allowedOrigins
    ) {
        JettyApplicationBootstrap bootstrap = new JettyApplicationBootstrap();
        bootstrap.setComponentManager(
            applicationContext.getSingleton(ComponentManager.class)
        );
        bootstrap.setHost("127.0.0.1");
        bootstrap.setPort(port);
        bootstrap.setManagementEnable(false);
        bootstrap.setCorsEnable(true);
        bootstrap.setAllowedOrigins(allowedOrigins);
        return bootstrap;
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static class ExposedJettyApplicationBootstrap
        extends JettyApplicationBootstrap {

        @Override
        public FilterHolder newCrossOriginFilter() {
            return super.newCrossOriginFilter();
        }
    }
}
