package com.tvd12.ezyhttp.server.core.test.servlet;

import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import com.tvd12.ezyhttp.server.core.servlet.NonBlockingRequestBodyReader;
import com.tvd12.test.assertion.Asserts;
import org.testng.annotations.Test;

import javax.servlet.AsyncContext;
import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

public class NonBlockingRequestBodyReaderTest {

    @Test
    public void readChunksUntilAllDataReadTest() throws Exception {
        // given
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        AsyncContext asyncContext = mock(AsyncContext.class);
        ChunkedServletInputStream inputStream = new ChunkedServletInputStream();
        RecordingCallback callback = new RecordingCallback();
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            inputStream,
            200,
            scheduler,
            callback
        );

        // when
        sut.start();
        inputStream.offer("hello ");
        sut.onDataAvailable();
        inputStream.offer("world");
        sut.onDataAvailable();
        sut.onAllDataRead();
        Thread.sleep(400);

        // then
        Asserts.assertEquals(callback.body.get(), "hello world");
        Asserts.assertEquals(callback.failedStatusCode.get(), 0);
        verify(asyncContext, times(1)).complete();
        scheduler.shutdownNow();
    }

    @Test
    public void timeoutBeforeAllDataReadTest() throws Exception {
        // given
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        AsyncContext asyncContext = mock(AsyncContext.class);
        ChunkedServletInputStream inputStream = new ChunkedServletInputStream();
        RecordingCallback callback = new RecordingCallback();
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            inputStream,
            50,
            scheduler,
            callback
        );

        // when
        sut.start();
        inputStream.offer("hel");
        sut.onDataAvailable();
        Thread.sleep(300);
        sut.onAllDataRead();

        // then
        Asserts.assertEquals(
            callback.failedStatusCode.get(),
            StatusCodes.REQUEST_TIMEOUT
        );
        Asserts.assertNull(callback.body.get());
        verify(asyncContext, times(1)).complete();
        scheduler.shutdownNow();
    }

    @Test
    public void errorAfterAllDataReadIgnoredTest() {
        // given
        AsyncContext asyncContext = mock(AsyncContext.class);
        ChunkedServletInputStream inputStream = new ChunkedServletInputStream();
        RecordingCallback callback = new RecordingCallback();
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            inputStream,
            0,
            null,
            callback
        );

        // when
        sut.start();
        sut.onAllDataRead();
        sut.onError(new IOException("closed"));

        // then
        Asserts.assertEquals(callback.body.get(), "");
        Asserts.assertEquals(callback.failedStatusCode.get(), 0);
        verify(asyncContext, times(1)).complete();
    }

    @Test
    public void callbackErrorStillCompletesTest() {
        // given
        AsyncContext asyncContext = mock(AsyncContext.class);
        doThrow(new IllegalStateException("completed")).when(asyncContext).complete();
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            new ChunkedServletInputStream(),
            0,
            null,
            new NonBlockingRequestBodyReader.Callback() {
                @Override
                public void onBodyRead(byte[] body) {
                    throw new IllegalStateException("handle error");
                }

                @Override
                public void onBodyReadFailed(int statusCode, Throwable e) {
                    throw new IllegalStateException("handle failure error");
                }
            }
        );

        // when
        sut.onAllDataRead();

        // then
        verify(asyncContext, times(1)).complete();
    }

    @Test
    public void readErrorTest() {
        // given
        AsyncContext asyncContext = mock(AsyncContext.class);
        ChunkedServletInputStream inputStream = new ChunkedServletInputStream();
        inputStream.exception = new HttpRequestException(413, "too large");
        inputStream.offer("data");
        RecordingCallback callback = new RecordingCallback();
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            inputStream,
            0,
            null,
            callback
        );

        // when
        sut.onDataAvailable();
        sut.onAllDataRead();

        // then
        Asserts.assertEquals(callback.failedStatusCode.get(), 413);
        Asserts.assertNull(callback.body.get());
        verify(asyncContext, times(1)).complete();
    }

    @Test
    public void getStatusCodeTest() {
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(
                new HttpRequestException(413, "too large")
            ),
            413
        );
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(
                new IOException(new HttpRequestException(408, "timeout"))
            ),
            408
        );
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(new CodeException(408)),
            408
        );
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(new CodeException(200)),
            StatusCodes.BAD_REQUEST
        );
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(new IOException("closed")),
            StatusCodes.BAD_REQUEST
        );
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(null),
            StatusCodes.BAD_REQUEST
        );
    }

    @Test
    public void getStatusCodeOutOfRangeAndInvalidCodeTest() {
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(new CodeException(600)),
            StatusCodes.BAD_REQUEST
        );
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(new StringCodeException()),
            StatusCodes.BAD_REQUEST
        );
        Asserts.assertEquals(
            NonBlockingRequestBodyReader.getStatusCode(new SelfCauseException()),
            StatusCodes.BAD_REQUEST
        );
    }

    @Test
    public void startWithoutTimeoutSchedulerTest() {
        // given
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        AsyncContext asyncContext = mock(AsyncContext.class);
        ChunkedServletInputStream inputStream = new ChunkedServletInputStream();
        RecordingCallback callback = new RecordingCallback();
        NonBlockingRequestBodyReader noSchedulerReader = new NonBlockingRequestBodyReader(
            asyncContext,
            inputStream,
            200,
            null,
            callback
        );
        NonBlockingRequestBodyReader noTimeoutReader = new NonBlockingRequestBodyReader(
            mock(AsyncContext.class),
            new ChunkedServletInputStream(),
            0,
            scheduler,
            new RecordingCallback()
        );

        // when
        noSchedulerReader.start();
        noTimeoutReader.start();
        inputStream.offer("hello");
        noSchedulerReader.onDataAvailable();
        noSchedulerReader.onAllDataRead();

        // then
        Asserts.assertEquals(callback.body.get(), "hello");
        verify(asyncContext, times(1)).complete();
        verify(scheduler, never()).schedule(any(Runnable.class), anyLong(), any());
    }

    @Test
    public void dataAvailableAfterDoneIgnoredTest() {
        // given
        AsyncContext asyncContext = mock(AsyncContext.class);
        ChunkedServletInputStream inputStream = new ChunkedServletInputStream();
        RecordingCallback callback = new RecordingCallback();
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            inputStream,
            0,
            null,
            callback
        );
        sut.start();
        sut.onAllDataRead();

        // when
        inputStream.offer("late");
        sut.onDataAvailable();

        // then
        Asserts.assertEquals(callback.body.get(), "");
        Asserts.assertEquals(inputStream.chunks.size(), 1);
        verify(asyncContext, times(1)).complete();
    }

    @Test
    public void timeoutAfterDoneIgnoredTest() {
        // given
        ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
        AsyncContext asyncContext = mock(AsyncContext.class);
        RecordingCallback callback = new RecordingCallback();
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            new ChunkedServletInputStream(),
            200,
            scheduler,
            callback
        );
        sut.start();
        org.mockito.ArgumentCaptor<Runnable> timeoutTask =
            org.mockito.ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler, times(1)).schedule(
            timeoutTask.capture(),
            eq(200L),
            eq(TimeUnit.MILLISECONDS)
        );
        sut.onAllDataRead();

        // when
        timeoutTask.getValue().run();

        // then
        Asserts.assertEquals(callback.body.get(), "");
        Asserts.assertEquals(callback.failedStatusCode.get(), 0);
        verify(asyncContext, times(1)).complete();
    }

    @Test
    public void failedCallbackErrorStillCompletesTest() {
        // given
        AsyncContext asyncContext = mock(AsyncContext.class);
        NonBlockingRequestBodyReader sut = new NonBlockingRequestBodyReader(
            asyncContext,
            new ChunkedServletInputStream(),
            0,
            null,
            new NonBlockingRequestBodyReader.Callback() {
                @Override
                public void onBodyRead(byte[] body) {}

                @Override
                public void onBodyReadFailed(int statusCode, Throwable e) {
                    throw new IllegalStateException("test");
                }
            }
        );
        sut.start();

        // when
        sut.onError(new IOException("broken"));

        // then
        verify(asyncContext, times(1)).complete();
    }

    public static class StringCodeException extends RuntimeException {

        public String getCode() {
            return "408";
        }
    }

    public static class SelfCauseException extends RuntimeException {

        @Override
        public synchronized Throwable getCause() {
            return this;
        }
    }

    public static class CodeException extends RuntimeException {

        private final int code;

        public CodeException(int code) {
            this.code = code;
        }

        public int getCode() {
            return code;
        }
    }

    private static class RecordingCallback
        implements NonBlockingRequestBodyReader.Callback {

        private final AtomicReference<String> body = new AtomicReference<>();
        private final AtomicInteger failedStatusCode = new AtomicInteger();

        @Override
        public void onBodyRead(byte[] body) {
            this.body.set(new String(body, StandardCharsets.UTF_8));
        }

        @Override
        public void onBodyReadFailed(int statusCode, Throwable e) {
            failedStatusCode.set(statusCode);
        }
    }

    private static class ChunkedServletInputStream extends ServletInputStream {

        private final Deque<byte[]> chunks = new ArrayDeque<>();
        private RuntimeException exception;

        void offer(String chunk) {
            chunks.offer(chunk.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public int read() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int read(byte[] b, int off, int len) {
            if (exception != null) {
                throw exception;
            }
            byte[] chunk = chunks.poll();
            if (chunk == null) {
                return 0;
            }
            System.arraycopy(chunk, 0, b, off, chunk.length);
            return chunk.length;
        }

        @Override
        public boolean isFinished() {
            return false;
        }

        @Override
        public boolean isReady() {
            return !chunks.isEmpty();
        }

        @Override
        public void setReadListener(ReadListener readListener) {}
    }
}
