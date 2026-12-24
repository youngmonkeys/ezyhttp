package com.tvd12.ezyhttp.server.core.servlet;

import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.servlet.AsyncContext;
import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class NonBlockingRequestBodyReader implements ReadListener {

    private final AsyncContext asyncContext;
    private final ServletInputStream inputStream;
    private final long timeout;
    private final ScheduledExecutorService timeoutScheduler;
    private final Callback callback;
    private final AtomicInteger state;
    private final ByteArrayOutputStream body;
    private final byte[] buffer;
    private volatile ScheduledFuture<?> timeoutFuture;

    private static final int STATE_READING = 0;
    private static final int STATE_PROCESSING = 1;
    private static final int STATE_DONE = 2;
    private static final int BUFFER_SIZE = 8 * 1024;
    private static final Logger LOGGER =
        LoggerFactory.getLogger(NonBlockingRequestBodyReader.class);

    public NonBlockingRequestBodyReader(
        AsyncContext asyncContext,
        ServletInputStream inputStream,
        long timeout,
        ScheduledExecutorService timeoutScheduler,
        Callback callback
    ) {
        this.asyncContext = asyncContext;
        this.inputStream = inputStream;
        this.timeout = timeout;
        this.timeoutScheduler = timeoutScheduler;
        this.callback = callback;
        this.state = new AtomicInteger(STATE_READING);
        this.body = new ByteArrayOutputStream();
        this.buffer = new byte[BUFFER_SIZE];
    }

    public void start() {
        if (timeout > 0 && timeoutScheduler != null) {
            timeoutFuture = timeoutScheduler.schedule(
                this::onReadTimeout,
                timeout,
                TimeUnit.MILLISECONDS
            );
        }
        inputStream.setReadListener(this);
    }

    @Override
    public void onDataAvailable() {
        try {
            while (state.get() == STATE_READING && inputStream.isReady()) {
                int read = inputStream.read(buffer);
                if (read < 0) {
                    break;
                }
                body.write(buffer, 0, read);
            }
        } catch (Throwable e) {
            fail(e);
        }
    }

    @Override
    public void onAllDataRead() {
        if (!state.compareAndSet(STATE_READING, STATE_PROCESSING)) {
            return;
        }
        cancelTimeout();
        try {
            callback.onBodyRead(body.toByteArray());
        } catch (Throwable e) {
            LOGGER.warn("handle request after reading body error", e);
        } finally {
            state.set(STATE_DONE);
            complete();
        }
    }

    @Override
    public void onError(Throwable e) {
        fail(e);
    }

    private void onReadTimeout() {
        if (state.compareAndSet(STATE_READING, STATE_DONE)) {
            failWithStatus(StatusCodes.REQUEST_TIMEOUT, null);
        }
    }

    private void fail(Throwable e) {
        if (state.compareAndSet(STATE_READING, STATE_DONE)) {
            cancelTimeout();
            failWithStatus(getStatusCode(e), e);
        }
    }

    private void failWithStatus(int statusCode, Throwable e) {
        try {
            callback.onBodyReadFailed(statusCode, e);
        } catch (Throwable ex) {
            LOGGER.info("handle read request body failure error", ex);
        } finally {
            complete();
        }
    }

    private void cancelTimeout() {
        ScheduledFuture<?> future = timeoutFuture;
        if (future != null) {
            future.cancel(false);
        }
    }

    private void complete() {
        try {
            asyncContext.complete();
        } catch (Throwable e) {
            LOGGER.debug("complete async context error", e);
        }
    }

    public static int getStatusCode(Throwable e) {
        Throwable current = e;
        while (current != null) {
            if (current instanceof HttpRequestException) {
                return ((HttpRequestException) current).getCode();
            }
            Integer code = getCodeByReflection(current);
            if (code != null && code >= 400 && code < 600) {
                return code;
            }
            current = current.getCause() != current ? current.getCause() : null;
        }
        return StatusCodes.BAD_REQUEST;
    }

    private static Integer getCodeByReflection(Throwable e) {
        try {
            Method method = e.getClass().getMethod("getCode");
            Object value = method.invoke(e);
            return value instanceof Integer ? (Integer) value : null;
        } catch (Exception ex) {
            return null;
        }
    }

    public interface Callback {

        void onBodyRead(byte[] body) throws Exception;

        void onBodyReadFailed(int statusCode, Throwable e);
    }
}
