package com.tvd12.ezyhttp.server.jetty.test.limit;

import com.tvd12.ezyhttp.server.core.ApplicationContext;
import com.tvd12.ezyhttp.server.core.ApplicationContextBuilder;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.jetty.JettyApplicationBootstrap;
import com.tvd12.ezyhttp.server.jetty.test.limit.HttpCall.Response;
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
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class JettySlowRequestBodyTest {

    private ApplicationContext applicationContext;
    private JettyApplicationBootstrap bootstrap;
    private String baseUrl;
    private int port;

    private static final int SLOW_CONNECTIONS = 24;
    private static final int REQUEST_BODY_TIMEOUT = 1500;

    @BeforeClass
    public void setUp() throws Exception {
        Path multipartDir = Files.createTempDirectory("ezyhttp-jetty-slow-body");
        port = freePort();
        baseUrl = "http://127.0.0.1:" + port;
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
        bootstrap.setMultipartLocation(multipartDir.toString());
        bootstrap.setMultipartMaxFileSize("16KB");
        bootstrap.setMultipartMaxRequestSize("16KB");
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
    public void slowJsonBodiesDoNotBlockOtherRequestsTest() throws Exception {
        // given
        List<Socket> slowSockets = new ArrayList<>();
        try {
            for (int i = 0; i < SLOW_CONNECTIONS; ++i) {
                slowSockets.add(openSlowJsonRequest());
            }
            Thread.sleep(200);

            // when
            long startTime = System.currentTimeMillis();
            Response response = HttpCall.post(
                baseUrl + "/limit/json",
                "application/json",
                "{\"who\":\"monkey\"}".getBytes(StandardCharsets.UTF_8),
                false
            );
            long elapsed = System.currentTimeMillis() - startTime;

            // then
            Assert.assertEquals(response.status, 200, response.toString());
            Assert.assertTrue(response.body.contains("json:6"), response.toString());
            Assert.assertTrue(elapsed < REQUEST_BODY_TIMEOUT, "elapsed: " + elapsed);
            Assert.assertEquals(LimitState.HANDLED_JSONS.get(), 1);
        } finally {
            closeAll(slowSockets);
        }
    }

    @Test
    public void slowJsonBodyTimedOutTest() throws Exception {
        // given
        try (Socket socket = openSlowJsonRequest()) {
            // when
            long startTime = System.currentTimeMillis();
            String statusLine = readStatusLine(socket);
            long elapsed = System.currentTimeMillis() - startTime;

            // then
            Assert.assertNotNull(statusLine);
            Assert.assertTrue(statusLine.contains(" 408"), statusLine);
            Assert.assertTrue(elapsed < REQUEST_BODY_TIMEOUT * 3, "elapsed: " + elapsed);
            Assert.assertEquals(LimitState.HANDLED_JSONS.get(), 0);
        }
    }

    @Test
    public void tricklingMultipartBodyTimedOutTest() throws Exception {
        // given
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(10000);
            String partialBody = "--" + HttpCall.BOUNDARY + "\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\nabc";
            write(
                socket,
                "POST /limit/upload?folder=avatars HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\n" +
                    "token: abc\r\n" +
                    "Content-Type: " + HttpCall.multipartContentType() + "\r\n" +
                    "Content-Length: 4096\r\n\r\n" +
                    partialBody
            );
            Thread trickleThread = new Thread(() -> trickle(socket));
            trickleThread.setDaemon(true);
            trickleThread.start();

            // when
            long startTime = System.currentTimeMillis();
            String statusLine = readStatusLine(socket);
            long elapsed = System.currentTimeMillis() - startTime;
            trickleThread.interrupt();

            // then
            Assert.assertTrue(
                statusLine == null || statusLine.matches("HTTP/1\\.1 [45]\\d\\d.*"),
                String.valueOf(statusLine)
            );
            Assert.assertTrue(elapsed < 5000, "elapsed: " + elapsed);
            Assert.assertEquals(LimitState.HANDLED_UPLOADS.get(), 0);
        }
    }

    private static void trickle(Socket socket) {
        try {
            for (int i = 0; i < 30 && !Thread.currentThread().isInterrupted(); ++i) {
                Thread.sleep(200);
                write(socket, "x");
            }
        } catch (Exception ignored) {
            // the server closed the connection
        }
    }

    @Test
    public void slowFormBodiesDoNotBlockOtherRequestsTest() throws Exception {
        // given
        List<Socket> slowSockets = new ArrayList<>();
        try {
            for (int i = 0; i < SLOW_CONNECTIONS; ++i) {
                slowSockets.add(openSlowFormRequest());
            }
            Thread.sleep(200);

            // when
            long startTime = System.currentTimeMillis();
            Response response = HttpCall.get(
                baseUrl + "/limit/ping",
                Collections.emptyMap()
            );
            long elapsed = System.currentTimeMillis() - startTime;

            // then
            Assert.assertEquals(response.status, 200, response.toString());
            Assert.assertTrue(response.body.contains("pong"), response.toString());
            Assert.assertTrue(elapsed < REQUEST_BODY_TIMEOUT, "elapsed: " + elapsed);
        } finally {
            closeAll(slowSockets);
        }
    }

    @Test
    public void slowFormBodyTimedOutTest() throws Exception {
        // given
        try (Socket socket = openSlowFormRequest()) {
            Thread trickleThread = new Thread(() -> trickle(socket));
            trickleThread.setDaemon(true);
            trickleThread.start();

            // when
            long startTime = System.currentTimeMillis();
            String statusLine = readStatusLine(socket);
            long elapsed = System.currentTimeMillis() - startTime;
            trickleThread.interrupt();

            // then
            Assert.assertNotNull(statusLine);
            Assert.assertTrue(statusLine.contains(" 408"), statusLine);
            Assert.assertTrue(elapsed < REQUEST_BODY_TIMEOUT * 3, "elapsed: " + elapsed);
        }
    }

    @Test
    public void slowMultipartBodiesDoNotBlockOtherRequestsTest() throws Exception {
        // given
        List<Socket> slowSockets = new ArrayList<>();
        try {
            for (int i = 0; i < SLOW_CONNECTIONS; ++i) {
                slowSockets.add(openSlowMultipartRequest());
            }
            Thread.sleep(200);

            // when
            long startTime = System.currentTimeMillis();
            Response response = HttpCall.get(
                baseUrl + "/limit/ping",
                Collections.emptyMap()
            );
            long elapsed = System.currentTimeMillis() - startTime;

            // then
            Assert.assertEquals(response.status, 200, response.toString());
            Assert.assertTrue(response.body.contains("pong"), response.toString());
            Assert.assertTrue(elapsed < REQUEST_BODY_TIMEOUT, "elapsed: " + elapsed);
        } finally {
            closeAll(slowSockets);
        }
    }

    private Socket openSlowMultipartRequest() throws IOException {
        Socket socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout(10000);
        String partialBody = "--" + HttpCall.BOUNDARY + "\r\n" +
            "Content-Disposition: form-data; name=\"folder\"\r\n\r\nav";
        write(
            socket,
            "POST /limit/upload?folder=avatars HTTP/1.1\r\n" +
                "Host: 127.0.0.1\r\n" +
                "token: abc\r\n" +
                "Content-Type: " + HttpCall.multipartContentType() + "\r\n" +
                "Content-Length: 16000\r\n\r\n" +
                partialBody
        );
        return socket;
    }

    private Socket openSlowFormRequest() throws IOException {
        Socket socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout(10000);
        write(
            socket,
            "POST /limit/params HTTP/1.1\r\n" +
                "Host: 127.0.0.1\r\n" +
                "Content-Type: application/x-www-form-urlencoded\r\n" +
                "Content-Length: 1048576\r\n\r\n" +
                "who=mon"
        );
        return socket;
    }

    private Socket openSlowJsonRequest() throws IOException {
        Socket socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout(10000);
        write(
            socket,
            "POST /limit/json HTTP/1.1\r\n" +
                "Host: 127.0.0.1\r\n" +
                "Content-Type: application/json\r\n" +
                "Content-Length: 100\r\n\r\n" +
                "{\"who\":\""
        );
        return socket;
    }

    private static void write(Socket socket, String data) throws IOException {
        OutputStream outputStream = socket.getOutputStream();
        outputStream.write(data.getBytes(StandardCharsets.UTF_8));
        outputStream.flush();
    }

    private static String readStatusLine(Socket socket) throws IOException {
        InputStream inputStream = socket.getInputStream();
        StringBuilder builder = new StringBuilder();
        try {
            int ch;
            while ((ch = inputStream.read()) != -1) {
                if (ch == '\n') {
                    break;
                }
                if (ch != '\r') {
                    builder.append((char) ch);
                }
            }
        } catch (SocketTimeoutException e) {
            throw e;
        } catch (IOException e) {
            return null;
        }
        return builder.length() == 0 ? null : builder.toString();
    }

    private static void closeAll(List<Socket> sockets) {
        for (Socket socket : sockets) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // ignored
            }
        }
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
