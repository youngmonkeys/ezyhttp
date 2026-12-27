package com.tvd12.ezyhttp.server.tomcat.test;

import com.tvd12.ezyhttp.core.constant.HttpMethod;
import com.tvd12.ezyhttp.server.core.handler.RequestHandler;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import com.tvd12.ezyhttp.server.core.request.RequestURI;
import com.tvd12.ezyhttp.server.core.view.Redirect;
import com.tvd12.ezyhttp.server.tomcat.TomcatApplicationBootstrap;
import com.tvd12.test.assertion.Asserts;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URL;

public class TomcatApplicationBootstrapSecurityTest {

    private int port;
    private TomcatApplicationBootstrap instance;

    private static final String REQUEST_URI = "/redirect";

    @BeforeClass
    public void setUp() throws Exception {
        ComponentManager componentManager = new ComponentManager();
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.GET, REQUEST_URI, false),
            new RedirectRequestHandler()
        );
        port = findFreePort();
        instance = new TomcatApplicationBootstrap();
        instance.setComponentManager(componentManager);
        instance.setPort(port);
        instance.setManagementEnable(false);
        instance.start();
    }

    @AfterClass
    public void tearDown() {
        instance.stop();
    }

    @Test
    public void httpRedirectTest() throws Exception {
        // given
        HttpURLConnection connection = connect();

        // when
        int status = connection.getResponseCode();

        // then
        Asserts.assertEquals(status, 302);
        Asserts.assertEquals(connection.getHeaderField("Location"), "/home");
        Asserts.assertNull(connection.getHeaderField("Server"));
        String cookie = connection.getHeaderField("Set-Cookie");
        Asserts.assertTrue(cookie.contains("SameSite=Lax"));
        Asserts.assertFalse(cookie.contains("Secure"));
    }

    @Test
    public void httpsRedirectTest() throws Exception {
        // given
        HttpURLConnection connection = connect();
        connection.setRequestProperty("X-Forwarded-Proto", "https");

        // when
        int status = connection.getResponseCode();

        // then
        Asserts.assertEquals(status, 302);
        String cookie = connection.getHeaderField("Set-Cookie");
        Asserts.assertTrue(cookie.contains("SameSite=Lax"));
        Asserts.assertTrue(cookie.contains("Secure"));
    }

    @Test
    public void traceShouldNotBeAllowedTest() throws Exception {
        // given
        HttpURLConnection connection = connect();
        connection.setRequestMethod("TRACE");

        // when
        int status = connection.getResponseCode();

        // then
        Asserts.assertEquals(status, 405);
    }

    private HttpURLConnection connect() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(
            "http://127.0.0.1:" + port + REQUEST_URI
        ).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        return connection;
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static class RedirectRequestHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return Redirect.builder()
                .uri("/home")
                .addCookie("name", "value")
                .build();
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return REQUEST_URI;
        }

        @Override
        public String getResponseContentType() {
            return null;
        }
    }
}
