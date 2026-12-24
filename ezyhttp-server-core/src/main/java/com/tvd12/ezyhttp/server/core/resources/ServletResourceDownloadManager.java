package com.tvd12.ezyhttp.server.core.resources;

import com.tvd12.ezyfox.concurrent.callback.EzyResultCallback;
import com.tvd12.ezyhttp.core.concurrent.HttpThreadFactory;
import com.tvd12.ezyhttp.core.resources.ResourceDownloadManager;

import javax.servlet.ServletOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class ServletResourceDownloadManager extends ResourceDownloadManager {

    protected final boolean nonBlocking;
    protected final long writeIdleTimeout;
    protected final Set<NonBlockingResourceWriter> writers;
    protected final ScheduledExecutorService writeIdleTimeoutScheduler;

    public static final long DEFAULT_WRITE_IDLE_TIMEOUT = 60 * 1000;
    private static final int MIN_NON_BLOCKING_BUFFER_SIZE = 8 * 1024;
    private static final long MAX_WRITE_IDLE_CHECK_PERIOD = 1000;

    public ServletResourceDownloadManager() {
        this(
            DEFAULT_CAPACITY,
            DEFAULT_THREAD_POOL_SIZE,
            DEFAULT_BUFFER_SIZE,
            true,
            DEFAULT_WRITE_IDLE_TIMEOUT
        );
    }

    public ServletResourceDownloadManager(
        int capacity,
        int threadPoolSize,
        int bufferSize,
        boolean nonBlocking,
        long writeIdleTimeout
    ) {
        super(capacity, threadPoolSize, bufferSize);
        this.nonBlocking = nonBlocking;
        this.writeIdleTimeout = writeIdleTimeout;
        this.writers = ConcurrentHashMap.newKeySet();
        this.writeIdleTimeoutScheduler = nonBlocking && writeIdleTimeout > 0
            ? newWriteIdleTimeoutScheduler()
            : null;
    }

    private ScheduledExecutorService newWriteIdleTimeoutScheduler() {
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(
            1,
            HttpThreadFactory.builder()
                .poolName("download-write-idle-timeout")
                .daemon(true)
                .build()
        );
        long period = Math.max(
            1,
            Math.min(MAX_WRITE_IDLE_CHECK_PERIOD, writeIdleTimeout / 2)
        );
        scheduler.scheduleWithFixedDelay(
            this::timeoutIdleWriters,
            period,
            period,
            TimeUnit.MILLISECONDS
        );
        return scheduler;
    }

    @Override
    public void drainAsync(
        InputStream from,
        OutputStream to,
        EzyResultCallback<Boolean> callback
    ) {
        if (nonBlocking
            && to instanceof ServletOutputStream
            && drainNonBlocking(from, (ServletOutputStream) to, callback)
        ) {
            return;
        }
        super.drainAsync(from, to, callback);
    }

    protected boolean drainNonBlocking(
        InputStream from,
        ServletOutputStream to,
        EzyResultCallback<Boolean> callback
    ) {
        NonBlockingResourceWriter writer = new NonBlockingResourceWriter(
            from,
            to,
            Math.max(bufferSize, MIN_NON_BLOCKING_BUFFER_SIZE),
            callback,
            writers::remove
        );
        writers.add(writer);
        try {
            to.setWriteListener(writer);
            return true;
        } catch (IllegalStateException | UnsupportedOperationException e) {
            writers.remove(writer);
            logger.debug("can not write non-blocking, fallback to blocking", e);
            return false;
        }
    }

    protected void timeoutIdleWriters() {
        long currentTime = System.currentTimeMillis();
        for (NonBlockingResourceWriter writer : writers) {
            if (writer.isIdleTimeout(currentTime, writeIdleTimeout)) {
                try {
                    writer.timeout(writeIdleTimeout);
                } catch (Throwable e) {
                    logger.info("timeout idle download writer error", e);
                }
            }
            if (writer.isDone()) {
                writers.remove(writer);
            }
        }
    }

    public int getNonBlockingWriterCount() {
        return writers.size();
    }

    @Override
    public void stop() {
        super.stop();
        if (writeIdleTimeoutScheduler != null) {
            writeIdleTimeoutScheduler.shutdownNow();
        }
    }
}
