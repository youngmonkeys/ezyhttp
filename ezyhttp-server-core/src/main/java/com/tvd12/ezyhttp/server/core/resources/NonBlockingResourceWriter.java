package com.tvd12.ezyhttp.server.core.resources;

import com.tvd12.ezyfox.concurrent.callback.EzyResultCallback;
import com.tvd12.ezyfox.util.EzyLoggable;

import javax.servlet.ServletOutputStream;
import javax.servlet.WriteListener;
import java.io.InputStream;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public class NonBlockingResourceWriter
    extends EzyLoggable
    implements WriteListener {

    private final InputStream inputStream;
    private final ServletOutputStream outputStream;
    private final byte[] buffer;
    private final EzyResultCallback<Boolean> callback;
    private final Consumer<NonBlockingResourceWriter> doneListener;
    private final AtomicBoolean done;
    private volatile long lastProgressTime;

    public NonBlockingResourceWriter(
        InputStream inputStream,
        ServletOutputStream outputStream,
        int bufferSize,
        EzyResultCallback<Boolean> callback,
        Consumer<NonBlockingResourceWriter> doneListener
    ) {
        this.inputStream = inputStream;
        this.outputStream = outputStream;
        this.buffer = new byte[bufferSize];
        this.callback = callback;
        this.doneListener = doneListener;
        this.done = new AtomicBoolean();
        this.lastProgressTime = System.currentTimeMillis();
    }

    @Override
    public void onWritePossible() {
        try {
            while (!done.get() && outputStream.isReady()) {
                int read = inputStream.read(buffer);
                if (read < 0) {
                    finish(null);
                    return;
                }
                if (read > 0) {
                    outputStream.write(buffer, 0, read);
                    lastProgressTime = System.currentTimeMillis();
                }
            }
        } catch (Exception e) {
            finish(e);
        }
    }

    @Override
    public void onError(Throwable e) {
        finish(
            e instanceof Exception
                ? (Exception) e
                : new IllegalStateException(e)
        );
    }

    public boolean isIdleTimeout(long currentTime, long idleTimeout) {
        return !done.get() && currentTime - lastProgressTime > idleTimeout;
    }

    public void timeout(long idleTimeout) {
        finish(
            new TimeoutException(
                "client did not read response in " + idleTimeout + "ms"
            )
        );
    }

    public boolean isDone() {
        return done.get();
    }

    private void finish(Exception exception) {
        if (!done.compareAndSet(false, true)) {
            return;
        }
        try {
            if (doneListener != null) {
                doneListener.accept(this);
            }
        } finally {
            notifyCallback(exception);
        }
    }

    private void notifyCallback(Exception exception) {
        try {
            if (exception == null) {
                callback.onResponse(Boolean.TRUE);
            } else {
                callback.onException(exception);
            }
        } catch (Throwable e) {
            logger.info("handle download result error", e);
        }
    }
}
