package com.tvd12.ezyhttp.client.test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.tvd12.ezyhttp.client.HttpClient;
import com.tvd12.ezyhttp.client.HttpClientProxy;
import com.tvd12.ezyhttp.client.request.GetRequest;
import com.tvd12.ezyhttp.client.request.UploadRequest;
import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import com.tvd12.ezyhttp.core.response.ResponseEntity;
import com.tvd12.test.assertion.Asserts;
import com.tvd12.test.reflect.MethodInvoker;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;

public class HttpClientFollowRedirectsTest {

    private HttpServer server;
    private String redirectUrl;
    private String targetUrl;
    private File storeLocation;
    private final AtomicInteger targetCalls = new AtomicInteger();

    private static final String TARGET_BODY = "target";

    @BeforeMethod
    public void setUp() throws Exception {
        targetCalls.set(0);
        storeLocation = Files.createTempDirectory("ezyhttp-redirect").toFile();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        redirectUrl = baseUrl + "/redirect.txt";
        targetUrl = baseUrl + "/target.txt";
        server.createContext("/redirect.txt", exchange -> {
            readRequestBody(exchange);
            exchange.getResponseHeaders().set("Location", targetUrl);
            exchange.sendResponseHeaders(StatusCodes.MOVED_TEMPORARILY, -1);
            exchange.close();
        });
        server.createContext("/target.txt", exchange -> {
            targetCalls.incrementAndGet();
            readRequestBody(exchange);
            byte[] body = TARGET_BODY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain");
            exchange.sendResponseHeaders(StatusCodes.OK, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterMethod
    public void tearDown() throws Exception {
        server.stop(0);
        File[] files = storeLocation.listFiles();
        if (files != null) {
            for (File file : files) {
                Files.deleteIfExists(file.toPath());
            }
        }
        Files.deleteIfExists(storeLocation.toPath());
    }

    @Test
    public void getFollowsRedirectByDefaultTest() throws Exception {
        // given
        HttpClient sut = HttpClient.builder().build();

        // when
        ResponseEntity response = sut.request(newGetRequest());

        // then
        Asserts.assertEquals(response.getStatus(), StatusCodes.OK);
        Asserts.assertEquals(response.getBody(), TARGET_BODY);
        Asserts.assertEquals(targetCalls.get(), 1);
    }

    @Test
    public void getDoesNotFollowRedirectTest() throws Exception {
        // given
        HttpClient sut = newNotFollowRedirectsClient();

        // when
        ResponseEntity response = sut.request(newGetRequest());

        // then
        assertRedirectResponse(response);
    }

    @Test
    public void proxyGetDoesNotFollowRedirectTest() throws Exception {
        // given
        HttpClientProxy sut = HttpClientProxy.builder()
            .requestQueueCapacity(1)
            .threadPoolSize(1)
            .autoStart(true)
            .followRedirects(false)
            .build();

        try {
            // when
            ResponseEntity response = sut.request(newGetRequest(), 5000);

            // then
            assertRedirectResponse(response);
        } finally {
            sut.close();
            sut.stop();
        }
    }

    @Test
    public void uploadDoesNotFollowRedirectTest() throws Exception {
        // given
        HttpClient sut = newNotFollowRedirectsClient();
        UploadRequest request = new UploadRequest()
            .setURL(redirectUrl)
            .setFileName("hello.txt")
            .setInputStream(
                new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8))
            );

        // when
        ResponseEntity response = sut.upload(request);

        // then
        assertRedirectResponse(response);
    }

    @Test
    public void downloadsFollowRedirectByDefaultTest() throws Exception {
        // given
        HttpClient sut = HttpClient.builder().build();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        // when
        sut.download(redirectUrl, storeLocation);
        sut.download(redirectUrl, outputStream);
        sut.download(redirectUrl, storeLocation, "renamed");

        // then
        Asserts.assertEquals(
            new String(outputStream.toByteArray(), StandardCharsets.UTF_8),
            TARGET_BODY
        );
        Asserts.assertEquals(targetCalls.get(), 3);
    }

    @Test
    public void downloadToFolderDoesNotFollowRedirectTest() {
        // given
        HttpClient sut = newNotFollowRedirectsClient();

        // when
        Throwable e = Asserts.assertThrows(() ->
            sut.download(redirectUrl, storeLocation)
        );

        // then
        assertDownloadRedirectException(e);
    }

    @Test
    public void downloadToOutputStreamDoesNotFollowRedirectTest() {
        // given
        HttpClient sut = newNotFollowRedirectsClient();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        // when
        Throwable e = Asserts.assertThrows(() ->
            sut.download(redirectUrl, outputStream)
        );

        // then
        assertDownloadRedirectException(e);
        Asserts.assertEquals(outputStream.size(), 0);
    }

    @Test
    public void downloadToNamedFileDoesNotFollowRedirectTest() {
        // given
        HttpClient sut = newNotFollowRedirectsClient();

        // when
        Throwable e = Asserts.assertThrows(() ->
            sut.download(redirectUrl, storeLocation, "renamed")
        );

        // then
        assertDownloadRedirectException(e);
    }

    @Test
    public void downloadWithoutRedirectWhenNotFollowRedirectsTest() throws Exception {
        // given
        HttpClient sut = newNotFollowRedirectsClient();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        // when
        sut.download(targetUrl, outputStream);

        // then
        Asserts.assertEquals(
            new String(outputStream.toByteArray(), StandardCharsets.UTF_8),
            TARGET_BODY
        );
        Asserts.assertEquals(targetCalls.get(), 1);
    }

    @Test
    public void checkDownloadRedirectWithErrorResponseTest() {
        // given
        HttpClient sut = newNotFollowRedirectsClient();
        HttpURLConnection connection = mock(HttpURLConnection.class);

        // when
        MethodInvoker.create()
            .object(sut)
            .method("checkDownloadRedirect")
            .param(HttpURLConnection.class, connection)
            .param(String.class, redirectUrl)
            .param(int.class, StatusCodes.BAD_REQUEST)
            .invoke();

        // then
        verifyNoMoreInteractions(connection);
    }

    private HttpClient newNotFollowRedirectsClient() {
        return HttpClient.builder()
            .followRedirects(false)
            .build();
    }

    private GetRequest newGetRequest() {
        return new GetRequest()
            .setURL(redirectUrl)
            .setResponseType(String.class);
    }

    private void assertRedirectResponse(ResponseEntity response) {
        Asserts.assertEquals(response.getStatus(), StatusCodes.MOVED_TEMPORARILY);
        Asserts.assertEquals(
            response.getHeader("Location"),
            targetUrl
        );
        Asserts.assertEquals(targetCalls.get(), 0);
    }

    private void assertDownloadRedirectException(Throwable e) {
        Asserts.assertTrue(e instanceof HttpRequestException);
        HttpRequestException exception = (HttpRequestException) e;
        Map<String, String> data = exception.getData();
        Asserts.assertEquals(exception.getCode(), StatusCodes.MOVED_TEMPORARILY);
        Asserts.assertEquals(data.get("location"), targetUrl);
        Asserts.assertEquals(targetCalls.get(), 0);
        File[] files = storeLocation.listFiles();
        Asserts.assertTrue(files != null && files.length == 0);
    }

    private static void readRequestBody(HttpExchange exchange) throws IOException {
        InputStream inputStream = exchange.getRequestBody();
        byte[] buffer = new byte[1024];
        int bytesRead;
        do {
            bytesRead = inputStream.read(buffer);
        } while (bytesRead != -1);
    }
}
