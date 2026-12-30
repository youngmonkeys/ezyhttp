package com.tvd12.ezyhttp.server.core.test.servlet;

import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import com.tvd12.ezyhttp.server.core.handler.RequestHandler;
import com.tvd12.ezyhttp.server.core.interceptor.RequestInterceptor;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import com.tvd12.ezyhttp.server.core.request.RequestURI;
import com.tvd12.ezyhttp.server.core.request.SimpleRequestArguments;
import com.tvd12.ezyhttp.server.core.servlet.BlockingServlet;
import com.tvd12.test.assertion.Asserts;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.Test;

import javax.servlet.AsyncContext;
import javax.servlet.AsyncEvent;
import javax.servlet.AsyncListener;
import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import javax.servlet.ServletOutputStream;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Matchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class BlockingServletNonBlockingBodyTest {

    private static final String REQUEST_URI = "/echo";
    private static final String BODY = "{\"who\":\"Monkey\"}";

    @Test
    public void readBodyNonBlockingThenHandleTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(
            Collections.singletonList(interceptor)
        );
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new ImmediateServletInputStream(BODY),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        Asserts.assertEquals(requestHandler.body.get(), BODY);
        Asserts.assertEquals(requestHandler.calls.get(), 1);
        verify(asyncContext, times(1)).setTimeout(0);
        verify(asyncContext, times(1)).complete();
        verify(response, times(1)).setStatus(StatusCodes.OK);
        verify(interceptor, never()).postHandle(any(), any());

        ArgumentCaptor<AsyncListener> listenerCaptor =
            ArgumentCaptor.forClass(AsyncListener.class);
        verify(asyncContext, times(1)).addListener(listenerCaptor.capture());
        listenerCaptor.getValue().onComplete(mock(AsyncEvent.class));
        verify(interceptor, times(1)).postHandle(any(), any());

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void readChunkedBodyNonBlockingTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            -1,
            ContentTypes.APPLICATION_JSON,
            new ImmediateServletInputStream(BODY),
            asyncContext
        );
        when(request.getHeader("Transfer-Encoding")).thenReturn("Chunked");
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        Asserts.assertEquals(requestHandler.body.get(), BODY);
        verify(request, times(1)).startAsync(any(), any());

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void readBodyTimeoutTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setRequestBodyTimeout(100);
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new StalledServletInputStream(),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);
        waitForComplete(asyncContext);

        // then
        verify(response, times(1)).setStatus(StatusCodes.REQUEST_TIMEOUT);
        verify(asyncContext, times(1)).complete();
        Asserts.assertEquals(requestHandler.calls.get(), 0);

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void readBodyErrorTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new FailedServletInputStream(new HttpRequestException(413, "too large")),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        verify(response, times(1)).setStatus(413);
        verify(asyncContext, times(1)).complete();
        Asserts.assertEquals(requestHandler.calls.get(), 0);

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void nonBlockingReadDisabledTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setRequestBodyNonBlockingRead(false);
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new BlockingServletInputStream(BODY),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        Asserts.assertEquals(requestHandler.body.get(), BODY);
        verify(request, never()).startAsync(any(), any());

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void formBodyReadNonBlockingTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            7,
            ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED,
            new ImmediateServletInputStream("who=one"),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        Asserts.assertEquals(requestHandler.body.get(), "who=one");
        Asserts.assertEquals(requestHandler.calls.get(), 1);
        verify(request, times(1)).startAsync(any(), any());
        verify(asyncContext, times(1)).complete();

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void emptyBodyReadSyncTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            0,
            ContentTypes.APPLICATION_JSON,
            new BlockingServletInputStream(""),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        Asserts.assertEquals(requestHandler.calls.get(), 1);
        verify(request, never()).startAsync(any(), any());

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void noRequestBodyTimeoutTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setRequestBodyTimeout(0);
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new ImmediateServletInputStream(BODY),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        Asserts.assertEquals(requestHandler.body.get(), BODY);
        verify(asyncContext, times(1)).complete();

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void asyncNotSupportedReadSyncTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new BlockingServletInputStream(BODY),
            mock(AsyncContext.class)
        );
        when(request.isAsyncSupported()).thenReturn(false);
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        Asserts.assertEquals(requestHandler.body.get(), BODY);
        verify(request, never()).startAsync(any(), any());

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void readBodyErrorAfterResponseCommittedTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new FailedServletInputStream(new HttpRequestException(413, "too large")),
            asyncContext
        );
        HttpServletResponse response = newResponse();
        when(response.isCommitted()).thenReturn(true);

        // when
        sut.service(request, response);

        // then
        verify(response, never()).setStatus(413);
        verify(asyncContext, times(1)).complete();
        Asserts.assertEquals(requestHandler.calls.get(), 0);

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void getInputStreamErrorTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        EchoRequestHandler requestHandler = addHandler(componentManager);
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new ImmediateServletInputStream(BODY),
            asyncContext
        );
        when(request.getInputStream()).thenThrow(new IOException("closed"));
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        verify(response, times(1)).setStatus(StatusCodes.INTERNAL_SERVER_ERROR);
        verify(asyncContext, times(1)).complete();
        Asserts.assertEquals(requestHandler.calls.get(), 0);

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void handlerErrorAfterBodyReadTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.POST, REQUEST_URI, false),
            new FailedRequestHandler()
        );
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        AsyncContext asyncContext = mock(AsyncContext.class);
        HttpServletRequest request = newRequest(
            BODY.length(),
            ContentTypes.APPLICATION_JSON,
            new ImmediateServletInputStream(BODY),
            asyncContext
        );
        HttpServletResponse response = newResponse();

        // when
        sut.service(request, response);

        // then
        verify(response, times(1)).setStatus(StatusCodes.INTERNAL_SERVER_ERROR);
        verify(asyncContext, times(1)).complete();

        sut.destroy();
        componentManager.destroy();
    }

    @Test
    public void isNonBlockingBodyReadableTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        ExposedBlockingServlet sut = new ExposedBlockingServlet(componentManager);
        sut.init();
        SimpleRequestArguments arguments = new SimpleRequestArguments();

        // when
        // then
        Asserts.assertFalse(
            sut.isReadable(
                newRequest(10, ContentTypes.APPLICATION_JSON, null, null),
                mock(RequestArguments.class)
            )
        );
        Asserts.assertTrue(sut.isReadable(newRequest(10, null, null, null), arguments));
        Asserts.assertTrue(sut.isReadable(newRequest(10, "text/plain", null, null), arguments));
        Asserts.assertFalse(
            sut.isReadable(
                newRequest(10, "multipart/form-data; boundary=abc", null, null),
                arguments
            )
        );
        Asserts.assertTrue(
            sut.isReadable(
                newRequest(10, ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED, null, null),
                arguments
            )
        );
        Asserts.assertFalse(
            sut.isReadable(newRequest(-1, ContentTypes.APPLICATION_JSON, null, null), arguments)
        );
        HttpServletRequest gzipRequest = newRequest(-1, ContentTypes.APPLICATION_JSON, null, null);
        when(gzipRequest.getHeader("Transfer-Encoding")).thenReturn("gzip");
        Asserts.assertFalse(sut.isReadable(gzipRequest, arguments));
        HttpServletRequest chunkedRequest =
            newRequest(-1, ContentTypes.APPLICATION_JSON, null, null);
        when(chunkedRequest.getHeader("Transfer-Encoding")).thenReturn("gzip, Chunked");
        Asserts.assertTrue(sut.isReadable(chunkedRequest, arguments));

        sut.destroy();
        componentManager.destroy();
    }

    private static class ExposedBlockingServlet extends BlockingServlet {

        ExposedBlockingServlet(ComponentManager componentManager) {
            super(componentManager);
        }

        boolean isReadable(HttpServletRequest request, RequestArguments arguments) {
            return isNonBlockingBodyReadable(request, arguments);
        }
    }

    public static class FailedRequestHandler extends EchoRequestHandler {

        @Override
        public Object handle(RequestArguments arguments) throws Exception {
            throw new IOException("handle failed");
        }
    }

    private static EchoRequestHandler addHandler(ComponentManager componentManager) {
        EchoRequestHandler requestHandler = new EchoRequestHandler();
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.POST, REQUEST_URI, false),
            requestHandler
        );
        return requestHandler;
    }

    private static HttpServletRequest newRequest(
        long contentLength,
        String contentType,
        ServletInputStream inputStream,
        AsyncContext asyncContext
    ) throws IOException {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.POST.toString());
        when(request.getRequestURI()).thenReturn(REQUEST_URI);
        when(request.getContentLengthLong()).thenReturn(contentLength);
        when(request.getContentLength()).thenReturn((int) contentLength);
        when(request.getContentType()).thenReturn(contentType);
        when(request.getInputStream()).thenReturn(inputStream);
        when(request.isAsyncSupported()).thenReturn(true);
        when(request.startAsync(any(), any())).thenReturn(asyncContext);
        return request;
    }

    private static HttpServletResponse newResponse() throws IOException {
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getOutputStream()).thenReturn(mock(ServletOutputStream.class));
        return response;
    }

    private static void waitForComplete(AsyncContext asyncContext) throws Exception {
        for (int i = 0; i < 100; ++i) {
            try {
                verify(asyncContext, times(1)).complete();
                return;
            } catch (Throwable e) {
                Thread.sleep(20);
            }
        }
    }

    private static String readAll(InputStream inputStream) throws IOException {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        byte[] buffer = new byte[64];
        int read;
        while ((read = inputStream.read(buffer)) > 0) {
            outputStream.write(buffer, 0, read);
        }
        return new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
    }

    public static class EchoRequestHandler implements RequestHandler {

        private final AtomicInteger calls = new AtomicInteger();
        private final AtomicReference<String> body = new AtomicReference<>();

        @Override
        public Object handle(RequestArguments arguments) throws Exception {
            calls.incrementAndGet();
            body.set(readAll(arguments.getInputStream()));
            return null;
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.POST;
        }

        @Override
        public String getRequestURI() {
            return REQUEST_URI;
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    private static class ImmediateServletInputStream extends ServletInputStream {

        private final ByteArrayInputStream inputStream;

        ImmediateServletInputStream(String body) {
            this.inputStream = new ByteArrayInputStream(
                body.getBytes(StandardCharsets.UTF_8)
            );
        }

        @Override
        public int read() {
            return inputStream.read();
        }

        @Override
        public int read(byte[] b, int off, int len) {
            return inputStream.read(b, off, len);
        }

        @Override
        public boolean isFinished() {
            return inputStream.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            try {
                readListener.onDataAvailable();
                readListener.onAllDataRead();
            } catch (IOException e) {
                readListener.onError(e);
            }
        }
    }

    private static class StalledServletInputStream extends ServletInputStream {

        @Override
        public int read() {
            throw new IllegalStateException("not ready");
        }

        @Override
        public boolean isFinished() {
            return false;
        }

        @Override
        public boolean isReady() {
            return false;
        }

        @Override
        public void setReadListener(ReadListener readListener) {}
    }

    private static class FailedServletInputStream extends ServletInputStream {

        private final RuntimeException exception;

        FailedServletInputStream(RuntimeException exception) {
            this.exception = exception;
        }

        @Override
        public int read() {
            throw exception;
        }

        @Override
        public int read(byte[] b, int off, int len) {
            throw exception;
        }

        @Override
        public boolean isFinished() {
            return false;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            try {
                readListener.onDataAvailable();
            } catch (IOException e) {
                readListener.onError(e);
            }
        }
    }

    private static class BlockingServletInputStream extends ServletInputStream {

        private final ByteArrayInputStream inputStream;

        BlockingServletInputStream(String body) {
            this.inputStream = new ByteArrayInputStream(
                body.getBytes(StandardCharsets.UTF_8)
            );
        }

        @Override
        public int read() {
            return inputStream.read();
        }

        @Override
        public boolean isFinished() {
            return inputStream.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener readListener) {
            throw new IllegalStateException("blocking stream");
        }
    }
}
