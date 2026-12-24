package com.tvd12.ezyhttp.server.jetty.test.download;

import com.tvd12.ezyhttp.core.io.BytesRangeFileInputStream;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import com.tvd12.ezyhttp.server.core.ApplicationContext;
import com.tvd12.ezyhttp.server.core.ApplicationContextBuilder;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.core.resources.ServletResourceDownloadManager;
import com.tvd12.ezyhttp.server.jetty.JettyApplicationBootstrap;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class JettyResourceDownloadTest {

    private ApplicationContext applicationContext;
    private JettyApplicationBootstrap bootstrap;
    private ServletResourceDownloadManager downloadManager;
    private byte[] video;
    private byte[] files;
    private int port;

    private static final int VIDEO_SIZE = 6 * 1024 * 1024;
    private static final int PART_SIZE = 4 * 1024 * 1024;
    private static final int ASYNC_TIMEOUT = 2000;
    private static final long WRITE_IDLE_TIMEOUT = 1000;

    @BeforeClass
    public void setUp() throws Exception {
        File folder = Files.createTempDirectory("ezyhttp-jetty-download").toFile();
        video = randomBytes(VIDEO_SIZE, 1);
        byte[] firstPart = randomBytes(PART_SIZE, 2);
        byte[] secondPart = randomBytes(PART_SIZE, 3);
        files = concat(firstPart, secondPart);
        DownloadState.videoFile = write(new File(folder, "video.mp4"), video);
        DownloadState.firstPartFile = write(new File(folder, "part-1.sql"), firstPart);
        DownloadState.secondPartFile = write(new File(folder, "part-2.sql"), secondPart);
        downloadManager = new ServletResourceDownloadManager(
            ResourceDownloadManager.DEFAULT_CAPACITY,
            ResourceDownloadManager.DEFAULT_THREAD_POOL_SIZE,
            ResourceDownloadManager.DEFAULT_BUFFER_SIZE,
            true,
            WRITE_IDLE_TIMEOUT
        );
        DownloadState.downloadManager = downloadManager;
        port = freePort();
        applicationContext = new ApplicationContextBuilder()
            .scan(getClass().getPackage().getName())
            .build();
        ComponentManager componentManager =
            applicationContext.getSingleton(ComponentManager.class);
        componentManager.setAsyncDefaultTimeout(ASYNC_TIMEOUT);
        bootstrap = new JettyApplicationBootstrap();
        bootstrap.setComponentManager(componentManager);
        bootstrap.setHost("127.0.0.1");
        bootstrap.setPort(port);
        bootstrap.setManagementEnable(false);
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
        if (downloadManager != null) {
            downloadManager.stop();
        }
    }

    @Test
    public void fullDownloadTest() throws Exception {
        // given
        // when
        RawResponse response = get("/download/video", null, 0);

        // then
        Assert.assertEquals(response.status, 200);
        Assert.assertEquals(response.header("content-length"), String.valueOf(VIDEO_SIZE));
        Assert.assertEquals(response.header("accept-ranges"), "bytes");
        Assert.assertTrue(response.complete);
        assertBytes(response.body, video);
    }

    @Test
    public void rangeDownloadTest() throws Exception {
        // given
        // when
        RawResponse response = get("/download/video", "bytes=100-199", 0);

        // then
        Assert.assertEquals(response.status, 206);
        Assert.assertEquals(response.header("content-range"), "bytes 100-199/" + VIDEO_SIZE);
        Assert.assertEquals(response.header("content-length"), "100");
        assertBytes(response.body, Arrays.copyOfRange(video, 100, 200));
    }

    @Test
    public void openEndedRangeDownloadTest() throws Exception {
        // given
        int from = VIDEO_SIZE - 1000;

        // when
        RawResponse response = get("/download/video", "bytes=" + from + "-", 0);

        // then
        Assert.assertEquals(response.status, 206);
        Assert.assertEquals(
            response.header("content-range"),
            "bytes " + from + "-" + (VIDEO_SIZE - 1) + "/" + VIDEO_SIZE
        );
        assertBytes(response.body, Arrays.copyOfRange(video, from, VIDEO_SIZE));
    }

    @Test
    public void openEndedRangeFromStartReturnsMaxChunkTest() throws Exception {
        // given
        int chunk = BytesRangeFileInputStream.MAX_CHUNK_LENGTH;

        // when
        RawResponse response = get("/download/video", "bytes=0-", 0);

        // then
        Assert.assertEquals(response.status, 206);
        Assert.assertEquals(
            response.header("content-range"),
            "bytes 0-" + (chunk - 1) + "/" + VIDEO_SIZE
        );
        Assert.assertEquals(response.header("content-length"), String.valueOf(chunk));
        assertBytes(response.body, Arrays.copyOfRange(video, 0, chunk));
    }

    @Test
    public void parallelDownloadsTest() throws Exception {
        // given
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Future<RawResponse>> futures = new ArrayList<>();

            // when
            for (int i = 0; i < 8; ++i) {
                futures.add(executor.submit(() -> get("/download/video", null, 0)));
            }

            // then
            for (Future<RawResponse> future : futures) {
                RawResponse response = future.get();
                Assert.assertEquals(response.status, 200);
                assertBytes(response.body, video);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void slowDownloadCutAtAsyncTimeoutThenResumedByRangeTest() throws Exception {
        // given
        long startTime = System.currentTimeMillis();

        // when
        RawResponse first = get("/download/video", null, 50);
        long elapsed = System.currentTimeMillis() - startTime;
        int received = first.body.length;
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(first.body);
        int resumeRequests = 0;
        while (body.size() < VIDEO_SIZE && resumeRequests < 10) {
            RawResponse rest = get("/download/video", "bytes=" + body.size() + "-", 0);
            Assert.assertEquals(rest.status, 206);
            Assert.assertTrue(rest.complete, "rest headers: " + rest.headers);
            Assert.assertTrue(
                rest.body.length <= BytesRangeFileInputStream.MAX_CHUNK_LENGTH,
                "rest length: " + rest.body.length
            );
            body.write(rest.body);
            ++resumeRequests;
        }

        // then
        Assert.assertEquals(first.status, 200);
        Assert.assertFalse(first.complete, "received: " + received);
        Assert.assertTrue(received > 0 && received < VIDEO_SIZE, "received: " + received);
        Assert.assertTrue(elapsed >= ASYNC_TIMEOUT, "elapsed: " + elapsed);
        Assert.assertTrue(elapsed < ASYNC_TIMEOUT + 10000, "elapsed: " + elapsed);
        Assert.assertTrue(resumeRequests > 1, "resume requests: " + resumeRequests);
        assertBytes(body.toByteArray(), video);
    }

    @Test
    public void slowDownloadByRangeChunksCompletesTest() throws Exception {
        // given
        int chunkSize = 1024 * 1024;
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        long startTime = System.currentTimeMillis();

        // when
        for (int from = 0; from < VIDEO_SIZE; from += chunkSize) {
            int to = Math.min(from + chunkSize, VIDEO_SIZE) - 1;
            RawResponse response = get("/download/video", "bytes=" + from + "-" + to, 10);
            Assert.assertEquals(response.status, 206);
            Assert.assertTrue(response.complete, "range " + from + "-" + to);
            body.write(response.body);
        }
        long elapsed = System.currentTimeMillis() - startTime;

        // then
        Assert.assertTrue(elapsed > ASYNC_TIMEOUT, "elapsed: " + elapsed);
        assertBytes(body.toByteArray(), video);
    }

    @Test
    public void slowDownloadWithLongHandlerTimeoutCompletesTest() throws Exception {
        // given
        long startTime = System.currentTimeMillis();

        // when
        RawResponse response = get("/download/video-long-timeout", null, 15);
        long elapsed = System.currentTimeMillis() - startTime;

        // then
        Assert.assertEquals(response.status, 200);
        Assert.assertTrue(response.complete);
        Assert.assertTrue(elapsed > ASYNC_TIMEOUT, "elapsed: " + elapsed);
        assertBytes(response.body, video);
    }

    @Test
    public void stalledClientIsCutAndOtherDownloadsContinueTest() throws Exception {
        // given
        Socket stalled = new Socket();
        stalled.setReceiveBufferSize(8 * 1024);
        stalled.connect(new java.net.InetSocketAddress("127.0.0.1", port));
        write(stalled, "GET /download/video HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n");
        try {
            Thread.sleep(300);

            // when
            RawResponse other = get("/download/video", null, 0);
            long deadline = System.currentTimeMillis() + 5000;
            while (downloadManager.getNonBlockingWriterCount() > 0
                && System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(100);
            }

            // then
            Assert.assertEquals(other.status, 200);
            assertBytes(other.body, video);
            Assert.assertEquals(downloadManager.getNonBlockingWriterCount(), 0);
            Assert.assertTrue(readUntilClosed(stalled) < VIDEO_SIZE);
        } finally {
            stalled.close();
        }
    }

    @Test
    public void drainAsyncFileListDownloadTest() throws Exception {
        // given
        // when
        RawResponse response = get("/download/files", null, 0);

        // then
        Assert.assertEquals(response.status, 200);
        assertBytes(response.body, files);
    }

    @Test
    public void slowDrainAsyncDownloadCutAtAsyncTimeoutTest() throws Exception {
        // given
        // when
        RawResponse response = get("/download/files", null, 400);

        // then
        Assert.assertEquals(response.status, 200);
        Assert.assertTrue(response.body.length < files.length, "received: " + response.body.length);
    }

    private RawResponse get(String uri, String range, long sleepPer16Kb) throws IOException {
        try (Socket socket = new Socket()) {
            socket.setReceiveBufferSize(16 * 1024);
            socket.connect(new java.net.InetSocketAddress("127.0.0.1", port));
            socket.setSoTimeout(15000);
            write(
                socket,
                "GET " + uri + " HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\n" +
                    (range != null ? "Range: " + range + "\r\n" : "") +
                    "Connection: close\r\n\r\n"
            );
            InputStream inputStream = socket.getInputStream();
            String statusLine = readLine(inputStream);
            Map<String, String> headers = new HashMap<>();
            String line;
            while (!(line = readLine(inputStream)).isEmpty()) {
                int index = line.indexOf(':');
                headers.put(
                    line.substring(0, index).trim().toLowerCase(Locale.ENGLISH),
                    line.substring(index + 1).trim()
                );
            }
            RawResponse response = new RawResponse();
            response.status = Integer.parseInt(statusLine.split(" ")[1]);
            response.headers = headers;
            boolean chunked = "chunked".equalsIgnoreCase(headers.get("transfer-encoding"));
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            try {
                int read;
                while ((read = inputStream.read(buffer)) != -1) {
                    raw.write(buffer, 0, read);
                    if (sleepPer16Kb > 0) {
                        Thread.sleep(sleepPer16Kb);
                    }
                }
            } catch (IOException e) {
                // the server closed the connection
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] rawBody = raw.toByteArray();
            if (chunked) {
                Dechunked dechunked = dechunk(rawBody);
                response.body = dechunked.body;
                response.complete = dechunked.complete;
            } else {
                response.body = rawBody;
                String contentLength = headers.get("content-length");
                response.complete = contentLength != null
                    && Long.parseLong(contentLength) == rawBody.length;
            }
            return response;
        }
    }

    private static void assertBytes(byte[] actual, byte[] expected) {
        int length = Math.min(actual.length, expected.length);
        int diffIndex = -1;
        for (int i = 0; i < length; ++i) {
            if (actual[i] != expected[i]) {
                diffIndex = i;
                break;
            }
        }
        Assert.assertTrue(
            diffIndex < 0 && actual.length == expected.length,
            "actual length: " + actual.length + ", expected length: " + expected.length +
                ", first diff index: " + diffIndex
        );
    }

    private static Dechunked dechunk(byte[] raw) {
        Dechunked answer = new Dechunked();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        int index = 0;
        while (true) {
            int lineEnd = indexOfCrlf(raw, index);
            if (lineEnd < 0) {
                break;
            }
            String sizeLine = new String(raw, index, lineEnd - index, StandardCharsets.US_ASCII);
            int size = Integer.parseInt(sizeLine.split(";")[0].trim(), 16);
            index = lineEnd + 2;
            if (size == 0) {
                answer.complete = true;
                break;
            }
            int available = Math.min(size, raw.length - index);
            body.write(raw, index, available);
            if (available < size) {
                break;
            }
            index += size + 2;
        }
        answer.body = body.toByteArray();
        return answer;
    }

    private static int indexOfCrlf(byte[] bytes, int from) {
        for (int i = from; i < bytes.length - 1; ++i) {
            if (bytes[i] == '\r' && bytes[i + 1] == '\n') {
                return i;
            }
        }
        return -1;
    }

    private static String readLine(InputStream inputStream) throws IOException {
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
        return builder.toString();
    }

    private static int readUntilClosed(Socket socket) throws IOException {
        socket.setSoTimeout(5000);
        InputStream inputStream = socket.getInputStream();
        byte[] buffer = new byte[64 * 1024];
        int total = 0;
        try {
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                total += read;
            }
        } catch (IOException e) {
            // the server closed the connection
        }
        return total;
    }

    private static void write(Socket socket, String data) throws IOException {
        OutputStream outputStream = socket.getOutputStream();
        outputStream.write(data.getBytes(StandardCharsets.UTF_8));
        outputStream.flush();
    }

    private static File write(File file, byte[] bytes) throws IOException {
        Files.write(file.toPath(), bytes);
        file.deleteOnExit();
        return file;
    }

    private static byte[] randomBytes(int size, long seed) {
        byte[] bytes = new byte[size];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] answer = new byte[first.length + second.length];
        System.arraycopy(first, 0, answer, 0, first.length);
        System.arraycopy(second, 0, answer, first.length, second.length);
        return answer;
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static class RawResponse {
        private int status;
        private Map<String, String> headers;
        private byte[] body;
        private boolean complete;

        private String header(String name) {
            return headers.get(name);
        }
    }

    private static class Dechunked {
        private byte[] body;
        private boolean complete;
    }
}
