package com.tvd12.ezyhttp.server.jetty.test.forwarded;

import com.tvd12.ezyhttp.server.core.ApplicationContext;
import com.tvd12.ezyhttp.server.core.ApplicationContextBuilder;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.jetty.JettyApplicationBootstrap;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class JettyForwardedRequestTest {

    private ApplicationContext trustedContext;
    private ApplicationContext untrustedContext;
    private JettyApplicationBootstrap trustedBootstrap;
    private JettyApplicationBootstrap untrustedBootstrap;
    private ApplicationContext disabledContext;
    private JettyApplicationBootstrap disabledBootstrap;
    private String disabledBaseUrl;
    private String trustedBaseUrl;
    private String untrustedBaseUrl;

    @BeforeClass
    public void setUp() throws Exception {
        int trustedPort = freePort();
        trustedBaseUrl = "http://127.0.0.1:" + trustedPort;
        trustedContext = newApplicationContext();
        trustedBootstrap = newBootstrap(trustedContext, trustedPort, null);
        trustedBootstrap.start();

        int untrustedPort = freePort();
        untrustedBaseUrl = "http://127.0.0.1:" + untrustedPort;
        untrustedContext = newApplicationContext();
        untrustedBootstrap = newBootstrap(
            untrustedContext,
            untrustedPort,
            "203\\.0\\.113\\.\\d{1,3}"
        );
        untrustedBootstrap.start();

        int disabledPort = freePort();
        disabledBaseUrl = "http://127.0.0.1:" + disabledPort;
        disabledContext = newApplicationContext();
        disabledBootstrap = newBootstrap(disabledContext, disabledPort, null);
        disabledBootstrap.setForwardedEnable(false);
        disabledBootstrap.setMinRequestDataRate(1);
        disabledBootstrap.start();
    }

    @AfterClass
    public void tearDown() {
        if (trustedBootstrap != null) {
            trustedBootstrap.stop();
        }
        if (untrustedBootstrap != null) {
            untrustedBootstrap.stop();
        }
        if (trustedContext != null) {
            trustedContext.destroy();
        }
        if (untrustedContext != null) {
            untrustedContext.destroy();
        }
        if (disabledBootstrap != null) {
            disabledBootstrap.stop();
        }
        if (disabledContext != null) {
            disabledContext.destroy();
        }
    }

    @Test
    public void forwardedHeadersFromTrustedProxyTest() throws Exception {
        // given
        // when
        String body = getInfo(trustedBaseUrl);

        // then
        Assert.assertTrue(body.contains("1.2.3.4|https|example.com"), body);
    }

    @Test
    public void forwardedHeadersFromUntrustedClientTest() throws Exception {
        // given
        // when
        String body = getInfo(untrustedBaseUrl);

        // then
        Assert.assertTrue(body.contains("127.0.0.1|http|127.0.0.1"), body);
        Assert.assertFalse(body.contains("1.2.3.4"), body);
        Assert.assertFalse(body.contains("example.com"), body);
    }

    @Test
    public void forwardedHeadersDisabledTest() throws Exception {
        // given
        // when
        String body = getInfo(disabledBaseUrl);

        // then
        Assert.assertTrue(body.contains("127.0.0.1|http|127.0.0.1"), body);
        Assert.assertFalse(body.contains("1.2.3.4"), body);
    }

    private static String getInfo(String baseUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection)
            new URL(baseUrl + "/forwarded/info").openConnection();
        connection.setRequestProperty("X-Forwarded-For", "1.2.3.4");
        connection.setRequestProperty("X-Forwarded-Proto", "https");
        connection.setRequestProperty("X-Forwarded-Host", "example.com");
        try (InputStream inputStream = connection.getInputStream()) {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int read;
            while ((read = inputStream.read(buffer)) > 0) {
                outputStream.write(buffer, 0, read);
            }
            return new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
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
        String trustedProxies
    ) {
        JettyApplicationBootstrap bootstrap = new JettyApplicationBootstrap();
        bootstrap.setComponentManager(
            applicationContext.getSingleton(ComponentManager.class)
        );
        bootstrap.setHost("127.0.0.1");
        bootstrap.setPort(port);
        bootstrap.setManagementEnable(false);
        bootstrap.setForwardedTrustedProxies(trustedProxies);
        return bootstrap;
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
