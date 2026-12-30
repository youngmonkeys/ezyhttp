package com.tvd12.ezyhttp.server.core.test.request;

import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import com.tvd12.ezyhttp.server.core.request.BufferedBodyHttpServletRequest;
import com.tvd12.test.assertion.Asserts;
import com.tvd12.test.reflect.FieldUtil;
import org.testng.annotations.Test;

import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import javax.servlet.http.HttpServletRequest;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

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

    @Test
    public void getParametersWithinLimitTest() {
        // given
        BufferedBodyHttpServletRequest sut = newFormRequest(
            "q=1&a=0",
            "&a=1&&a=x%20y&=ignored&b&c=&",
            6
        );

        // when
        Map<String, String[]> parameters = sut.getParameterMap();

        // then
        Asserts.assertEquals(
            String.join(",", parameters.keySet()),
            "q,a,b,c"
        );
        Asserts.assertEquals(
            String.join(",", parameters.get("a")),
            "0,1,x y"
        );
        Asserts.assertEquals(sut.getParameter("q"), "1");
        Asserts.assertEquals(sut.getParameter("b"), "");
        Asserts.assertEquals(sut.getParameter("c"), "");
    }

    @Test
    public void getParametersTooManyDistinctNamesTest() {
        // given
        BufferedBodyHttpServletRequest sut = newFormRequest(
            null,
            "a=1&b=2&c=3&d=4",
            3
        );

        // when
        Throwable e = Asserts.assertThrows(sut::getParameterMap);

        // then
        Asserts.assertEqualsType(e, HttpBadRequestException.class);
    }

    @Test
    public void getParametersTooManySameNameTest() {
        // given
        BufferedBodyHttpServletRequest withValues = newFormRequest(
            null,
            "a=1&a=1&a=1&a=1",
            3
        );
        BufferedBodyHttpServletRequest withoutValues = newFormRequest(
            null,
            "a&a&a&a",
            3
        );

        // when
        Throwable e1 = Asserts.assertThrows(withValues::getParameterMap);
        Throwable e2 = Asserts.assertThrows(withoutValues::getParameterMap);

        // then
        Asserts.assertEqualsType(e1, HttpBadRequestException.class);
        Asserts.assertEqualsType(e2, HttpBadRequestException.class);
    }

    @Test
    public void getParametersTooManyInQueryStringAndBodyTest() {
        // given
        BufferedBodyHttpServletRequest sut = newFormRequest(
            "a=1&b=2",
            "a=3&b=4",
            3
        );

        // when
        Throwable e = Asserts.assertThrows(sut::getParameterMap);

        // then
        Asserts.assertEqualsType(e, HttpBadRequestException.class);
    }

    @Test
    public void getParametersUnlimitedTest() {
        // given
        BufferedBodyHttpServletRequest sut = newFormRequest(
            null,
            String.join("&", Collections.nCopies(2000, "a=1")),
            -1
        );

        // when
        String[] values = sut.getParameterValues("a");

        // then
        Asserts.assertEquals(values.length, 2000);
    }

    @Test
    public void getParameterAccessorsTest() {
        // given
        BufferedBodyHttpServletRequest sut = newFormRequest(
            "q=1",
            "a=2&a=3",
            -1
        );

        // when
        String[] values = sut.getParameterValues("a");
        values[0] = "changed";

        // then
        Asserts.assertEquals(
            String.join(",", Collections.list(sut.getParameterNames())),
            "q,a"
        );
        Asserts.assertEquals(
            String.join(",", sut.getParameterValues("a")),
            "2,3"
        );
        Asserts.assertNull(sut.getParameter("unknown"));
        Asserts.assertNull(sut.getParameterValues("unknown"));
    }

    @Test
    public void getParameterWithEmptyValuesTest() {
        // given
        BufferedBodyHttpServletRequest sut = newFormRequest(null, "", -1);
        FieldUtil.setFieldValue(
            sut,
            "parameters",
            Collections.singletonMap("a", new String[0])
        );

        // when
        // then
        Asserts.assertNull(sut.getParameter("a"));
    }

    @Test
    public void getParametersIgnoreNotFormBodyTest() {
        // given
        HttpServletRequest jsonRequest = mock(HttpServletRequest.class);
        when(jsonRequest.getQueryString()).thenReturn("q=1");
        when(jsonRequest.getContentType()).thenReturn(
            ContentTypes.APPLICATION_JSON
        );
        HttpServletRequest noContentTypeRequest = mock(HttpServletRequest.class);
        when(noContentTypeRequest.getQueryString()).thenReturn("q=1");
        byte[] body = "a=2".getBytes(StandardCharsets.UTF_8);

        // when
        Map<String, String[]> jsonParameters =
            new BufferedBodyHttpServletRequest(jsonRequest, body)
                .getParameterMap();
        Map<String, String[]> noContentTypeParameters =
            new BufferedBodyHttpServletRequest(noContentTypeRequest, body)
                .getParameterMap();

        // then
        Asserts.assertEquals(
            String.join(",", jsonParameters.keySet()),
            "q"
        );
        Asserts.assertEquals(
            String.join(",", noContentTypeParameters.keySet()),
            "q"
        );
    }

    @Test
    public void getParametersByEncodingTest() {
        // given
        byte[] utf8Body = "a=\u00e0".getBytes(StandardCharsets.UTF_8);
        byte[] latinBody = "a=\u00e0".getBytes(StandardCharsets.ISO_8859_1);

        // when
        String latinValue = newFormRequest("ISO-8859-1", latinBody)
            .getParameter("a");
        String unknownEncodingValue = newFormRequest("unknown-charset", utf8Body)
            .getParameter("a");

        // then
        Asserts.assertEquals(latinValue, "\u00e0");
        Asserts.assertEquals(unknownEncodingValue, "\u00e0");
    }

    @Test
    public void getParameterInvalidEscapeTest() {
        // given
        BufferedBodyHttpServletRequest sut = newFormRequest(null, "a=%zz", -1);

        // when
        // then
        Asserts.assertEquals(sut.getParameter("a"), "%zz");
    }

    @Test
    public void getBodyTest() {
        // given
        byte[] body = BODY.getBytes(StandardCharsets.UTF_8);
        ExposedBodyRequest sut = new ExposedBodyRequest(
            mock(HttpServletRequest.class),
            body
        );

        // when
        // then
        Asserts.assertTrue(sut.exposeBody() == body);
    }

    private static class ExposedBodyRequest
        extends BufferedBodyHttpServletRequest {

        ExposedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request, body);
        }

        byte[] exposeBody() {
            return getBody();
        }
    }

    private static BufferedBodyHttpServletRequest newFormRequest(
        String encoding,
        byte[] body
    ) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCharacterEncoding()).thenReturn(encoding);
        when(request.getContentType()).thenReturn(
            ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED
        );
        return new BufferedBodyHttpServletRequest(request, body);
    }

    private static BufferedBodyHttpServletRequest newFormRequest(
        String queryString,
        String body,
        int maxParameterCount
    ) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getQueryString()).thenReturn(queryString);
        when(request.getContentType()).thenReturn(
            ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED
        );
        return new BufferedBodyHttpServletRequest(
            request,
            body.getBytes(StandardCharsets.UTF_8),
            maxParameterCount
        );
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
