package com.tvd12.ezyhttp.server.core.test.resources;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.servlet.ServletOutputStream;
import javax.servlet.WriteListener;

import org.testng.annotations.Test;

import com.tvd12.ezyfox.concurrent.callback.EzyResultCallback;
import com.tvd12.ezyhttp.server.core.resources.NonBlockingResourceWriter;
import com.tvd12.test.assertion.Asserts;

public class NonBlockingResourceWriterTest {

    @Test
    public void writeAllWhenReadyTest() {
        // given
        RecordingOutputStream outputStream = new RecordingOutputStream();
        outputStream.readyTimes = Integer.MAX_VALUE;
        RecordingCallback callback = new RecordingCallback();
        AtomicInteger doneCount = new AtomicInteger();
        NonBlockingResourceWriter writer = new NonBlockingResourceWriter(
            new ByteArrayInputStream("hello world".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            4,
            callback,
            it -> doneCount.incrementAndGet()
        );

        // when
        writer.onWritePossible();

        // then
        Asserts.assertEquals(outputStream.toUtf8(), "hello world");
        Asserts.assertEquals(callback.result.get(), Boolean.TRUE);
        Asserts.assertNull(callback.exception.get());
        Asserts.assertEquals(callback.count.get(), 1);
        Asserts.assertEquals(doneCount.get(), 1);
        Asserts.assertTrue(writer.isDone());
    }

    @Test
    public void stopWhenNotReadyAndResumeTest() {
        // given
        RecordingOutputStream outputStream = new RecordingOutputStream();
        outputStream.readyTimes = 1;
        RecordingCallback callback = new RecordingCallback();
        NonBlockingResourceWriter writer = new NonBlockingResourceWriter(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            2,
            callback,
            null
        );

        // when
        writer.onWritePossible();

        // then
        Asserts.assertEquals(outputStream.toUtf8(), "he");
        Asserts.assertEquals(callback.count.get(), 0);
        Asserts.assertFalse(writer.isDone());

        // when
        outputStream.readyTimes = Integer.MAX_VALUE;
        writer.onWritePossible();

        // then
        Asserts.assertEquals(outputStream.toUtf8(), "hello");
        Asserts.assertEquals(callback.result.get(), Boolean.TRUE);
        Asserts.assertTrue(writer.isDone());
    }

    @Test
    public void writeErrorTest() throws Exception {
        // given
        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(outputStream.isReady()).thenReturn(true);
        IOException error = new IOException("broken pipe");
        doThrow(error).when(outputStream).write(any(byte[].class), anyInt(), anyInt());
        RecordingCallback callback = new RecordingCallback();
        AtomicInteger doneCount = new AtomicInteger();
        NonBlockingResourceWriter writer = new NonBlockingResourceWriter(
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            outputStream,
            8,
            callback,
            it -> doneCount.incrementAndGet()
        );

        // when
        writer.onWritePossible();
        writer.onWritePossible();

        // then
        Asserts.assertEquals(callback.exception.get(), error);
        Asserts.assertEquals(callback.count.get(), 1);
        Asserts.assertEquals(doneCount.get(), 1);
        verify(outputStream, times(1)).write(any(byte[].class), anyInt(), anyInt());
    }

    @Test
    public void onErrorWithExceptionTest() {
        // given
        RecordingCallback callback = new RecordingCallback();
        NonBlockingResourceWriter writer = newWriter(callback);
        IOException error = new IOException("test");

        // when
        writer.onError(error);

        // then
        Asserts.assertEquals(callback.exception.get(), error);
        Asserts.assertTrue(writer.isDone());
    }

    @Test
    public void onErrorWithThrowableTest() {
        // given
        RecordingCallback callback = new RecordingCallback();
        NonBlockingResourceWriter writer = newWriter(callback);
        Error error = new Error("test");

        // when
        writer.onError(error);

        // then
        Asserts.assertEquals(
            callback.exception.get().getClass(),
            IllegalStateException.class
        );
        Asserts.assertEquals(callback.exception.get().getCause(), error);
    }

    @Test
    public void idleTimeoutTest() {
        // given
        RecordingCallback callback = new RecordingCallback();
        AtomicInteger doneCount = new AtomicInteger();
        NonBlockingResourceWriter writer = new NonBlockingResourceWriter(
            new ByteArrayInputStream(new byte[0]),
            mock(ServletOutputStream.class),
            8,
            callback,
            it -> doneCount.incrementAndGet()
        );
        long now = System.currentTimeMillis();

        // when
        // then
        Asserts.assertFalse(writer.isIdleTimeout(now, 60000));
        Asserts.assertTrue(writer.isIdleTimeout(now + 1000, 500));

        // when
        writer.timeout(500);
        writer.timeout(500);

        // then
        Asserts.assertEquals(callback.exception.get().getClass(), TimeoutException.class);
        Asserts.assertEquals(callback.count.get(), 1);
        Asserts.assertEquals(doneCount.get(), 1);
        Asserts.assertFalse(writer.isIdleTimeout(now + 1000, 500));
    }

    @Test
    public void callbackErrorStillNotifyDoneListenerTest() {
        // given
        @SuppressWarnings("unchecked")
        EzyResultCallback<Boolean> callback = mock(EzyResultCallback.class);
        doThrow(new IllegalStateException("test")).when(callback).onResponse(Boolean.TRUE);
        RecordingOutputStream outputStream = new RecordingOutputStream();
        outputStream.readyTimes = Integer.MAX_VALUE;
        AtomicInteger doneCount = new AtomicInteger();
        NonBlockingResourceWriter writer = new NonBlockingResourceWriter(
            new ByteArrayInputStream(new byte[0]),
            outputStream,
            8,
            callback,
            it -> doneCount.incrementAndGet()
        );

        // when
        writer.onWritePossible();

        // then
        Asserts.assertEquals(doneCount.get(), 1);
        verify(callback, times(1)).onResponse(Boolean.TRUE);
        verify(callback, never()).onException(any(Exception.class));
    }

    @Test
    public void readZeroBytesThenContinueTest() {
        // given
        RecordingOutputStream outputStream = new RecordingOutputStream();
        outputStream.readyTimes = Integer.MAX_VALUE;
        RecordingCallback callback = new RecordingCallback();
        java.io.InputStream inputStream = new java.io.InputStream() {
            private int calls;

            @Override
            public int read() {
                throw new UnsupportedOperationException();
            }

            @Override
            public int read(byte[] b, int off, int len) {
                ++calls;
                if (calls == 1) {
                    return 0;
                }
                if (calls == 2) {
                    b[off] = 'a';
                    return 1;
                }
                return -1;
            }
        };
        NonBlockingResourceWriter writer = new NonBlockingResourceWriter(
            inputStream,
            outputStream,
            8,
            callback,
            null
        );

        // when
        writer.onWritePossible();

        // then
        Asserts.assertEquals(outputStream.toUtf8(), "a");
        Asserts.assertEquals(callback.result.get(), Boolean.TRUE);
    }

    private NonBlockingResourceWriter newWriter(RecordingCallback callback) {
        return new NonBlockingResourceWriter(
            new ByteArrayInputStream(new byte[0]),
            mock(ServletOutputStream.class),
            8,
            callback,
            null
        );
    }

    private static class RecordingOutputStream extends ServletOutputStream {
        private final ByteArrayOutputStream data = new ByteArrayOutputStream();
        private volatile int readyTimes;

        @Override
        public boolean isReady() {
            if (readyTimes <= 0) {
                return false;
            }
            if (readyTimes != Integer.MAX_VALUE) {
                --readyTimes;
            }
            return true;
        }

        @Override
        public void setWriteListener(WriteListener writeListener) {}

        @Override
        public void write(int b) {
            data.write(b);
        }

        @Override
        public void write(byte[] b, int off, int len) {
            data.write(b, off, len);
        }

        private String toUtf8() {
            return new String(data.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static class RecordingCallback implements EzyResultCallback<Boolean> {
        private final AtomicInteger count = new AtomicInteger();
        private final AtomicReference<Boolean> result = new AtomicReference<>();
        private final AtomicReference<Exception> exception = new AtomicReference<>();

        @Override
        public void onResponse(Boolean response) {
            count.incrementAndGet();
            result.set(response);
        }

        @Override
        public void onException(Exception e) {
            count.incrementAndGet();
            exception.set(e);
        }
    }
}
