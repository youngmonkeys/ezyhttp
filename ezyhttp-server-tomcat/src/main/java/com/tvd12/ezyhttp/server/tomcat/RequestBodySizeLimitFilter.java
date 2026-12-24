package com.tvd12.ezyhttp.server.tomcat;

import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;

import javax.servlet.*;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class RequestBodySizeLimitFilter implements Filter {

    private final long maxRequestBodySize;
    private final long maxMultipartRequestSize;
    private final long requestBodyTimeout;
    private final long minRequestDataRate;

    public static final int PAYLOAD_TOO_LARGE = 413;
    public static final int REQUEST_TIMEOUT = 408;
    private static final long DATA_RATE_GRACE_PERIOD = 1000;

    public RequestBodySizeLimitFilter(
        long maxRequestBodySize,
        long maxMultipartRequestSize
    ) {
        this(maxRequestBodySize, maxMultipartRequestSize, 0, 0);
    }

    public RequestBodySizeLimitFilter(
        long maxRequestBodySize,
        long maxMultipartRequestSize,
        long requestBodyTimeout,
        long minRequestDataRate
    ) {
        this.maxRequestBodySize = maxRequestBodySize;
        this.maxMultipartRequestSize = maxMultipartRequestSize;
        this.requestBodyTimeout = requestBodyTimeout;
        this.minRequestDataRate = minRequestDataRate;
    }

    @Override
    public void init(FilterConfig filterConfig) {}

    @Override
    public void doFilter(
        ServletRequest request,
        ServletResponse response,
        FilterChain chain
    ) throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest)) {
            chain.doFilter(request, response);
            return;
        }
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        boolean multipart = isMultipartRequest(httpRequest);
        long limit = multipart
            ? maxMultipartRequestSize
            : maxRequestBodySize;
        if (limit >= 0 && httpRequest.getContentLengthLong() > limit) {
            ((HttpServletResponse) response).setStatus(PAYLOAD_TOO_LARGE);
            return;
        }
        if (multipart
            || (limit < 0 && requestBodyTimeout <= 0 && minRequestDataRate <= 0)
        ) {
            chain.doFilter(request, response);
            return;
        }
        chain.doFilter(
            new SizeLimitHttpServletRequest(
                httpRequest,
                limit < 0 ? Long.MAX_VALUE : limit,
                requestBodyTimeout,
                minRequestDataRate
            ),
            response
        );
    }

    @Override
    public void destroy() {}

    private static boolean isMultipartRequest(HttpServletRequest request) {
        String contentType = ContentTypes.getContentType(
            request.getContentType()
        );
        return contentType != null
            && ContentTypes.MULTIPART_FORM_DATA.equalsIgnoreCase(
                contentType.trim()
            );
    }

    private static void checkRequestBodySize(long size, long limit) {
        if (size > limit) {
            throw new HttpRequestException(
                PAYLOAD_TOO_LARGE,
                "Request body is too large: " + size + ">" + limit
            );
        }
    }

    private static class SizeLimitHttpServletRequest
        extends HttpServletRequestWrapper {

        private final long limit;
        private final long requestBodyTimeout;
        private final long minRequestDataRate;
        private final long startTime;
        private ServletInputStream inputStream;

        SizeLimitHttpServletRequest(
            HttpServletRequest request,
            long limit,
            long requestBodyTimeout,
            long minRequestDataRate
        ) {
            super(request);
            this.limit = limit;
            this.requestBodyTimeout = requestBodyTimeout;
            this.minRequestDataRate = minRequestDataRate;
            this.startTime = System.currentTimeMillis();
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (inputStream == null) {
                inputStream = new SizeLimitServletInputStream(
                    super.getInputStream(),
                    limit,
                    requestBodyTimeout,
                    minRequestDataRate,
                    startTime
                );
            }
            return inputStream;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            String encoding = getCharacterEncoding();
            return new BufferedReader(
                new InputStreamReader(
                    getInputStream(),
                    encoding != null
                        ? encoding
                        : StandardCharsets.ISO_8859_1.name()
                )
            );
        }
    }

    private static class SizeLimitServletInputStream
        extends ServletInputStream {

        private final ServletInputStream inputStream;
        private final long limit;
        private final long requestBodyTimeout;
        private final long minRequestDataRate;
        private final long startTime;
        private long read;

        SizeLimitServletInputStream(
            ServletInputStream inputStream,
            long limit,
            long requestBodyTimeout,
            long minRequestDataRate,
            long startTime
        ) {
            this.inputStream = inputStream;
            this.limit = limit;
            this.requestBodyTimeout = requestBodyTimeout;
            this.minRequestDataRate = minRequestDataRate;
            this.startTime = startTime;
        }

        @Override
        public int read() throws IOException {
            checkRequestBodyTimeout();
            int value = inputStream.read();
            if (value >= 0) {
                addRead(1);
            }
            return value;
        }

        @SuppressWarnings("NullableProblems")
        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            checkRequestBodyTimeout();
            int count = inputStream.read(b, off, len);
            if (count > 0) {
                addRead(count);
            }
            return count;
        }

        private void addRead(int count) {
            read += count;
            checkRequestBodySize(read, limit);
            checkRequestBodyTimeout();
            checkMinRequestDataRate();
        }

        private void checkRequestBodyTimeout() {
            if (requestBodyTimeout > 0
                && System.currentTimeMillis() - startTime > requestBodyTimeout
            ) {
                throw new HttpRequestException(
                    REQUEST_TIMEOUT,
                    "Request body was not received in " + requestBodyTimeout + "ms"
                );
            }
        }

        private void checkMinRequestDataRate() {
            if (minRequestDataRate <= 0) {
                return;
            }
            long elapsed = System.currentTimeMillis() - startTime;
            if (elapsed > DATA_RATE_GRACE_PERIOD
                && read * 1000 / elapsed < minRequestDataRate
            ) {
                throw new HttpRequestException(
                    REQUEST_TIMEOUT,
                    "Request body data rate is lower than " +
                        minRequestDataRate + " bytes/s"
                );
            }
        }

        @Override
        public boolean isFinished() {
            return inputStream.isFinished();
        }

        @Override
        public boolean isReady() {
            return inputStream.isReady();
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            inputStream.setReadListener(readListener);
        }

        @Override
        public void close() throws IOException {
            inputStream.close();
        }
    }
}
