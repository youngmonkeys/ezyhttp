package com.tvd12.ezyhttp.server.jetty.test.limit;

import com.tvd12.ezyhttp.server.core.ApplicationContext;
import com.tvd12.ezyhttp.server.core.ApplicationContextBuilder;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.jetty.JettyApplicationBootstrap;
import org.eclipse.jetty.server.HttpConfiguration;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class JettyRequestIdleTimeoutTest {

    private ApplicationContext applicationContext;
    private JettyApplicationBootstrap bootstrap;
    private int port;

    private static final int REQUEST_BODY_TIMEOUT = 10000;
    private static final int REQUEST_IDLE_TIMEOUT = 500;

    @BeforeClass
    public void setUp() throws Exception {
        port = freePort();
        applicationContext = new ApplicationContextBuilder()
            .scan(getClass().getPackage().getName())
            .build();
        ComponentManager componentManager =
            applicationContext.getSingleton(ComponentManager.class);
        componentManager.setRequestBodyTimeout(REQUEST_BODY_TIMEOUT);
        bootstrap = new JettyApplicationBootstrap();
        bootstrap.setComponentManager(componentManager);
        bootstrap.setHost("127.0.0.1");
        bootstrap.setPort(port);
        bootstrap.setManagementEnable(false);
        bootstrap.setRequestBodyTimeout(REQUEST_BODY_TIMEOUT);
        bootstrap.setRequestIdleTimeout(REQUEST_IDLE_TIMEOUT);
        bootstrap.start();
    }

    @AfterClass
    public void tearDown() {
        if (bootstrap != null) {
            bootstrap.stop();
        }
        if (applicationContext != null) {
            applicationContext.destroy();
        }
    }

    @BeforeMethod
    public void resetState() {
        LimitState.reset();
    }

    @Test
    public void stalledJsonBodyCutByRequestIdleTimeoutTest() throws Exception {
        // given
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(10000);
            write(
                socket,
                "POST /limit/json HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: 100\r\n\r\n" +
                    "{\"who\":\""
            );

            // when
            long startTime = System.currentTimeMillis();
            String statusLine = readStatusLine(socket);
            long elapsed = System.currentTimeMillis() - startTime;

            // then
            Assert.assertNotNull(statusLine);
            Assert.assertTrue(statusLine.contains(" 400"), statusLine);
            Assert.assertTrue(elapsed < REQUEST_BODY_TIMEOUT / 2, "elapsed: " + elapsed);
            Assert.assertEquals(LimitState.HANDLED_JSONS.get(), 0);
        }
    }

    @Test
    public void requestIdleTimeoutDefaultUsesJettyDefaultTest() {
        // given
        long jettyDefault = new HttpConfiguration().getIdleTimeout();
        ExposedJettyApplicationBootstrap instance = new ExposedJettyApplicationBootstrap();

        // when
        HttpConfiguration httpConfig = instance.newHttpConfiguration();

        // then
        Assert.assertEquals(httpConfig.getIdleTimeout(), jettyDefault);
    }

    @Test
    public void requestIdleTimeoutConfiguredTest() {
        // given
        ExposedJettyApplicationBootstrap instance = new ExposedJettyApplicationBootstrap();
        instance.setRequestIdleTimeout(3000);

        // when
        HttpConfiguration httpConfig = instance.newHttpConfiguration();

        // then
        Assert.assertEquals(httpConfig.getIdleTimeout(), 3000);
    }

    private static class ExposedJettyApplicationBootstrap extends JettyApplicationBootstrap {
        @Override
        public HttpConfiguration newHttpConfiguration() {
            return super.newHttpConfiguration();
        }
    }

    private static void write(Socket socket, String data) throws IOException {
        OutputStream outputStream = socket.getOutputStream();
        outputStream.write(data.getBytes(StandardCharsets.UTF_8));
        outputStream.flush();
    }

    private static String readStatusLine(Socket socket) throws IOException {
        InputStream inputStream = socket.getInputStream();
        StringBuilder builder = new StringBuilder();
        int ch;
        while ((ch = inputStream.read()) != -1) {
            if (ch == '\n') {
                break;
            }
            if (ch != '\r') {
                builder.append((char) ch);
            }
        }
        return builder.length() == 0 ? null : builder.toString();
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
