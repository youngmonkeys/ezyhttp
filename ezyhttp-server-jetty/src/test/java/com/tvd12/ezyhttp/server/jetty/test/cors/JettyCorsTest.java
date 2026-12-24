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

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class JettyCorsTest {

    private ApplicationContext anyOriginContext;
    private ApplicationContext allowedOriginContext;
    private JettyApplicationBootstrap anyOriginBootstrap;
    private JettyApplicationBootstrap allowedOriginBootstrap;
    private int anyOriginPort;
    private int allowedOriginPort;

    private static final String ALLOWED_ORIGIN = "https://app.example.com";
    private static final String EVIL_ORIGIN = "https://evil.example.com";
    private static final String ALLOW_CREDENTIALS =
        CrossOriginFilter.ALLOW_CREDENTIALS_PARAM;

    @BeforeClass
    public void setUp() throws Exception {
        anyOriginPort = freePort();
        anyOriginContext = newApplicationContext();
        anyOriginBootstrap = newBootstrap(anyOriginContext, anyOriginPort, "*");
        anyOriginBootstrap.start();

        allowedOriginPort = freePort();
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
        Map<String, String> headers = get(anyOriginPort, EVIL_ORIGIN);

        // when
        String allowOrigin = headers.get("access-control-allow-origin");
        String allowCredentials = headers.get("access-control-allow-credentials");

        // then
        Asserts.assertEquals(allowOrigin, EVIL_ORIGIN);
        Asserts.assertNull(allowCredentials);
    }

    @Test
    public void allowedOriginWithCredentialsTest() throws Exception {
        // given
        Map<String, String> headers = get(allowedOriginPort, ALLOWED_ORIGIN);

        // when
        String allowOrigin = headers.get("access-control-allow-origin");
        String allowCredentials = headers.get("access-control-allow-credentials");

        // then
        Asserts.assertEquals(allowOrigin, ALLOWED_ORIGIN);
        Asserts.assertEquals(allowCredentials, "true");
    }

    @Test
    public void notAllowedOriginTest() throws Exception {
        // given
        Map<String, String> headers = get(allowedOriginPort, EVIL_ORIGIN);

        // when
        String allowOrigin = headers.get("access-control-allow-origin");
        String allowCredentials = headers.get("access-control-allow-credentials");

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
        Asserts.assertEquals(
            initParameter(ALLOWED_ORIGIN, true, ALLOW_CREDENTIALS),
            "true"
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

    private static Map<String, String> get(
        int port,
        String origin
    ) throws Exception {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            OutputStream outputStream = socket.getOutputStream();
            outputStream.write(
                (
                    "GET /cors/not-found HTTP/1.1\r\n" +
                        "Host: 127.0.0.1:" + port + "\r\n" +
                        "Origin: " + origin + "\r\n" +
                        "Connection: close\r\n\r\n"
                ).getBytes(StandardCharsets.US_ASCII)
            );
            outputStream.flush();
            InputStream inputStream = socket.getInputStream();
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = inputStream.read(buffer)) > 0) {
                response.write(buffer, 0, read);
            }
            String text = new String(response.toByteArray(), StandardCharsets.ISO_8859_1);
            int headerEnd = text.indexOf("\r\n\r\n");
            String head = headerEnd < 0 ? text : text.substring(0, headerEnd);
            Map<String, String> headers = new HashMap<>();
            String[] lines = head.split("\r\n");
            for (int i = 1; i < lines.length; ++i) {
                int colon = lines[i].indexOf(':');
                if (colon > 0) {
                    headers.put(
                        lines[i].substring(0, colon).trim().toLowerCase(),
                        lines[i].substring(colon + 1).trim()
                    );
                }
            }
            return headers;
        }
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
