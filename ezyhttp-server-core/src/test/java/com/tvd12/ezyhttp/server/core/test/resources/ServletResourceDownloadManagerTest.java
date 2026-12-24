package com.tvd12.ezyhttp.server.core.test.resources;

import static com.tvd12.ezyhttp.server.core.constant.PropertyNames.RESOURCE_DOWNLOAD_BUFFER_SIZE;
import static com.tvd12.ezyhttp.server.core.constant.PropertyNames.RESOURCE_DOWNLOAD_CAPACITY;
import static com.tvd12.ezyhttp.server.core.constant.PropertyNames.RESOURCE_DOWNLOAD_NON_BLOCKING;
import static com.tvd12.ezyhttp.server.core.constant.PropertyNames.RESOURCE_DOWNLOAD_THREAD_POOL_SIZE;
import static com.tvd12.ezyhttp.server.core.constant.PropertyNames.RESOURCE_DOWNLOAD_WRITE_IDLE_TIMEOUT;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import javax.servlet.ServletOutputStream;
import javax.servlet.WriteListener;

import org.mockito.ArgumentCaptor;
import org.testng.annotations.Test;

import com.tvd12.ezyfox.bean.EzyPropertyFetcher;
import com.tvd12.ezyfox.concurrent.callback.EzyResultCallback;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;
import com.tvd12.ezyhttp.server.core.resources.NonBlockingResourceWriter;
import com.tvd12.ezyhttp.server.core.resources.ResourceResolvers;
import com.tvd12.ezyhttp.server.core.resources.ServletResourceDownloadManager;
import com.tvd12.test.assertion.Asserts;

public class ServletResourceDownloadManagerTest {

    @Test
    public void nonServletOutputStreamUseBlockingTest() throws Exception {
        // given
        ServletResourceDownloadManager sut = new ServletResourceDownloadManager();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        LatchCallback callback = new LatchCallback();

        // when
        sut.drainAsync(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            callback
        );

        // then
        Asserts.assertTrue(callback.await());
        Asserts.assertEquals(callback.result.get(), Boolean.TRUE);
        Asserts.assertEquals(
            new String(outputStream.toByteArray(), StandardCharsets.UTF_8),
            "hello"
        );
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 0);
        sut.stop();
    }

    @Test
    public void servletOutputStreamUseNonBlockingTest() throws Exception {
        // given
        ServletResourceDownloadManager sut = new ServletResourceDownloadManager();
        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(outputStream.isReady()).thenReturn(true);
        LatchCallback callback = new LatchCallback();

        // when
        sut.drainAsync(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            callback
        );

        // then
        ArgumentCaptor<WriteListener> listenerCaptor =
            ArgumentCaptor.forClass(WriteListener.class);
        verify(outputStream).setWriteListener(listenerCaptor.capture());
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 1);
        Asserts.assertEquals(callback.latch.getCount(), 1L);

        // when
        listenerCaptor.getValue().onWritePossible();

        // then
        Asserts.assertTrue(callback.await());
        Asserts.assertEquals(callback.result.get(), Boolean.TRUE);
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 0);
        verify(outputStream).write(any(byte[].class), anyInt(), anyInt());
        sut.stop();
    }

    @Test
    public void setWriteListenerErrorFallbackToBlockingTest() throws Exception {
        // given
        ServletResourceDownloadManager sut = new ServletResourceDownloadManager();
        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        doThrow(new IllegalStateException("not async"))
            .when(outputStream)
            .setWriteListener(any(WriteListener.class));
        LatchCallback callback = new LatchCallback();

        // when
        sut.drainAsync(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            callback
        );

        // then
        Asserts.assertTrue(callback.await());
        Asserts.assertEquals(callback.result.get(), Boolean.TRUE);
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 0);
        verify(outputStream).write(any(byte[].class), anyInt(), anyInt());
        sut.stop();
    }

    @Test
    public void nonBlockingDisabledTest() throws Exception {
        // given
        ServletResourceDownloadManager sut = new ServletResourceDownloadManager(
            100,
            1,
            1024,
            false,
            1000
        );
        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        LatchCallback callback = new LatchCallback();

        // when
        sut.drainAsync(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            callback
        );

        // then
        Asserts.assertTrue(callback.await());
        verify(outputStream, never()).setWriteListener(any(WriteListener.class));
        verify(outputStream).write(any(byte[].class), anyInt(), anyInt());
        sut.stop();
    }

    @Test
    public void clientNotReadTimeoutTest() throws Exception {
        // given
        ServletResourceDownloadManager sut = new ServletResourceDownloadManager(
            100,
            1,
            1024,
            true,
            200
        );
        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(outputStream.isReady()).thenReturn(false);
        LatchCallback callback = new LatchCallback();

        // when
        long startTime = System.currentTimeMillis();
        sut.drainAsync(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            callback
        );

        // then
        Asserts.assertTrue(callback.await());
        long elapsedTime = System.currentTimeMillis() - startTime;
        Asserts.assertTrue(elapsedTime >= 200);
        Asserts.assertTrue(elapsedTime < 3000);
        Asserts.assertEquals(callback.exception.get().getClass(), TimeoutException.class);
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 0);
        sut.stop();
    }

    @Test
    public void slowClientDoesNotBlockOthersTest() throws Exception {
        // given
        ServletResourceDownloadManager sut = new ServletResourceDownloadManager(
            100,
            1,
            1024,
            true,
            60000
        );
        ServletOutputStream slowOutputStream = mock(ServletOutputStream.class);
        when(slowOutputStream.isReady()).thenReturn(false);
        LatchCallback slowCallback = new LatchCallback();
        ByteArrayOutputStream fastOutputStream = new ByteArrayOutputStream();
        LatchCallback fastCallback = new LatchCallback();

        // when
        sut.drainAsync(
            new ByteArrayInputStream(new byte[1024 * 1024]),
            slowOutputStream,
            slowCallback
        );
        sut.drainAsync(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            fastOutputStream,
            fastCallback
        );

        // then
        Asserts.assertTrue(fastCallback.await());
        Asserts.assertEquals(slowCallback.latch.getCount(), 1L);
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 1);
        sut.stop();
    }

    @Test
    public void createDownloadManagerTest() {
        // given
        EzyPropertyFetcher propertyFetcher = mock(EzyPropertyFetcher.class);
        when(
            propertyFetcher.getProperty(
                RESOURCE_DOWNLOAD_CAPACITY,
                int.class,
                ResourceDownloadManager.DEFAULT_CAPACITY
            )
        ).thenReturn(100);
        when(
            propertyFetcher.getProperty(
                RESOURCE_DOWNLOAD_THREAD_POOL_SIZE,
                int.class,
                ResourceDownloadManager.DEFAULT_THREAD_POOL_SIZE
            )
        ).thenReturn(1);
        when(
            propertyFetcher.getProperty(
                RESOURCE_DOWNLOAD_BUFFER_SIZE,
                int.class,
                ResourceDownloadManager.DEFAULT_BUFFER_SIZE
            )
        ).thenReturn(1024);
        when(
            propertyFetcher.getProperty(
                RESOURCE_DOWNLOAD_NON_BLOCKING,
                boolean.class,
                true
            )
        ).thenReturn(true);
        when(
            propertyFetcher.getProperty(
                RESOURCE_DOWNLOAD_WRITE_IDLE_TIMEOUT,
                long.class,
                ServletResourceDownloadManager.DEFAULT_WRITE_IDLE_TIMEOUT
            )
        ).thenReturn(1000L);

        // when
        ResourceDownloadManager downloadManager =
            ResourceResolvers.createDownloadManager(propertyFetcher);

        // then
        Asserts.assertEquals(
            downloadManager.getClass(),
            ServletResourceDownloadManager.class
        );
        downloadManager.stop();
    }

    @Test
    public void noWriteIdleTimeoutTest() throws Exception {
        // given
        ServletResourceDownloadManager sut = new ServletResourceDownloadManager(
            100,
            1,
            1024,
            true,
            0
        );
        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        LatchCallback callback = new LatchCallback();

        // when
        sut.drainAsync(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            callback
        );

        // then
        verify(outputStream).setWriteListener(any(WriteListener.class));
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 1);
        sut.stop();
    }

    @Test
    public void timeoutWriterErrorTest() {
        // given
        ExposedServletResourceDownloadManager sut =
            new ExposedServletResourceDownloadManager();
        FailedTimeoutWriter writer = new FailedTimeoutWriter();
        sut.addWriter(writer);

        // when
        sut.timeoutIdleWriters();

        // then
        Asserts.assertEquals(writer.timeoutCalls, 1);
        Asserts.assertEquals(sut.getNonBlockingWriterCount(), 1);
        sut.stop();
    }

    private static class ExposedServletResourceDownloadManager
        extends ServletResourceDownloadManager {

        ExposedServletResourceDownloadManager() {
            super(100, 1, 1024, true, 60000);
        }

        void addWriter(NonBlockingResourceWriter writer) {
            writers.add(writer);
        }

        @Override
        public void timeoutIdleWriters() {
            super.timeoutIdleWriters();
        }
    }

    private static class FailedTimeoutWriter extends NonBlockingResourceWriter {

        private int timeoutCalls;

        FailedTimeoutWriter() {
            super(
                new ByteArrayInputStream(new byte[0]),
                mock(ServletOutputStream.class),
                8,
                new LatchCallback(),
                null
            );
        }

        @Override
        public boolean isIdleTimeout(long currentTime, long idleTimeout) {
            return true;
        }

        @Override
        public void timeout(long idleTimeout) {
            ++timeoutCalls;
            throw new IllegalStateException("test");
        }
    }

    private static class LatchCallback implements EzyResultCallback<Boolean> {
        private final CountDownLatch latch = new CountDownLatch(1);
        private final AtomicReference<Boolean> result = new AtomicReference<>();
        private final AtomicReference<Exception> exception = new AtomicReference<>();

        @Override
        public void onResponse(Boolean response) {
            result.set(response);
            latch.countDown();
        }

        @Override
        public void onException(Exception e) {
            exception.set(e);
            latch.countDown();
        }

        private boolean await() throws InterruptedException {
            return latch.await(5, TimeUnit.SECONDS);
        }
    }
}
