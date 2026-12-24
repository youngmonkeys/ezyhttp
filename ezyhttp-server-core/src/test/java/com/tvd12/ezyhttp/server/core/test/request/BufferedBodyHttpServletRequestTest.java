package com.tvd12.ezyhttp.server.core.test.request;

import com.tvd12.ezyhttp.server.core.request.BufferedBodyHttpServletRequest;
import com.tvd12.test.assertion.Asserts;
import org.testng.annotations.Test;

import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import javax.servlet.http.HttpServletRequest;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class BufferedBodyHttpServletRequestTest {

    private static final String BODY = "xin ch\u00e0o";

    @Test
    public void getInputStreamTest() throws Exception {
        // given
        BufferedBodyHttpServletRequest sut = newRequest(null);

        // when
        ServletInputStream inputStream = sut.getInputStream();
        byte[] buffer = new byte[64];
        int first = inputStream.read();
        int read = inputStream.read(buffer, 0, buffer.length);

        // then
        byte[] expected = BODY.getBytes(StandardCharsets.UTF_8);
        Asserts.assertEquals(first, (int) expected[0]);
        Asserts.assertEquals(read, expected.length - 1);
        Asserts.assertTrue(inputStream.isFinished());
        Asserts.assertTrue(inputStream.isReady());
        Asserts.assertEquals(inputStream.available(), 0);
        Asserts.assertEquals(sut.getContentLength(), expected.length);
        Asserts.assertEquals(sut.getContentLengthLong(), (long) expected.length);
        Asserts.assertEquals(sut.getInputStream().read(), (int) expected[0]);
    }

    @Test
    public void getReaderWithEncodingTest() throws Exception {
        // given
        BufferedBodyHttpServletRequest sut = newRequest("UTF-8");

        // when
        BufferedReader reader = sut.getReader();

        // then
        Asserts.assertEquals(reader.readLine(), BODY);
    }

    @Test
    public void getReaderWithoutEncodingTest() throws Exception {
        // given
        BufferedBodyHttpServletRequest sut = newRequest(null);

        // when
        BufferedReader reader = sut.getReader();

        // then
        Asserts.assertEquals(
            reader.readLine(),
            new String(BODY.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1)
        );
    }

    @Test
    public void setReadListenerTest() throws Exception {
        // given
        BufferedBodyHttpServletRequest sut = newRequest(null);
        ReadListener readListener = mock(ReadListener.class);

        // when
        sut.getInputStream().setReadListener(readListener);

        // then
        verify(readListener, times(1)).onDataAvailable();
        verify(readListener, times(1)).onAllDataRead();
    }

    @Test
    public void setReadListenerEmptyBodyTest() throws Exception {
        // given
        BufferedBodyHttpServletRequest sut = new BufferedBodyHttpServletRequest(
            mock(HttpServletRequest.class),
            new byte[0]
        );
        ReadListener readListener = mock(ReadListener.class);

        // when
        sut.getInputStream().setReadListener(readListener);

        // then
        verify(readListener, never()).onDataAvailable();
        verify(readListener, times(1)).onAllDataRead();
    }

    @Test
    public void setReadListenerErrorTest() throws Exception {
        // given
        BufferedBodyHttpServletRequest sut = newRequest(null);
        ReadListener readListener = mock(ReadListener.class);
        IOException exception = new IOException("test");
        doThrow(exception).when(readListener).onDataAvailable();

        // when
        sut.getInputStream().setReadListener(readListener);

        // then
        verify(readListener, times(1)).onError(exception);
    }

    private static BufferedBodyHttpServletRequest newRequest(String encoding) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCharacterEncoding()).thenReturn(encoding);
        return new BufferedBodyHttpServletRequest(
            request,
            BODY.getBytes(StandardCharsets.UTF_8)
        );
    }
}
