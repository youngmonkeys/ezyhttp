package com.tvd12.ezyhttp.server.jetty.test;

import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.exception.HttpBadRequestException;
import com.tvd12.ezyhttp.server.jetty.BufferedBodyJettyRequest;
import com.tvd12.test.assertion.Asserts;
import com.tvd12.test.reflect.FieldUtil;
import org.eclipse.jetty.server.Request;
import org.testng.annotations.Test;

import javax.servlet.MultipartConfigElement;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.Part;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BufferedBodyJettyRequestTest {

    private static final String BOUNDARY = "----abc";
    private static final String MULTIPART_CONTENT_TYPE =
        "multipart/form-data; boundary=" + BOUNDARY;

    @Test
    public void notMultipartRequestTest() throws Exception {
        // given
        Part part = mock(Part.class);
        Collection<Part> parts = Collections.singletonList(part);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getContentType()).thenReturn(
            ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED
        );
        when(request.getParts()).thenReturn(parts);
        when(request.getPart("file")).thenReturn(part);
        BufferedBodyJettyRequest sut = new BufferedBodyJettyRequest(
            request,
            "a=1&a=2".getBytes(StandardCharsets.UTF_8),
            -1
        );

        // when
        // then
        Asserts.assertTrue(sut.getParts() == parts);
        Asserts.assertTrue(sut.getPart("file") == part);
        Asserts.assertEquals(sut.getParameter("a"), "1");
        Asserts.assertEquals(
            String.join(",", Collections.list(sut.getParameterNames())),
            "a"
        );
        Asserts.assertEquals(
            String.join(",", sut.getParameterValues("a")),
            "1,2"
        );
        Asserts.assertEquals(
            String.join(",", sut.getParameterMap().keySet()),
            "a"
        );
    }

    @Test
    public void multipartRequestTest() throws Exception {
        // given
        HttpServletRequest request = newMultipartRequest(
            "q=1&&=ignored&empty&a=x%20y&bad=%zz",
            null
        );
        BufferedBodyJettyRequest sut = newMultipartSut(
            request,
            multipartBody("xin ch\u00e0o"),
            StandardCharsets.UTF_8
        );

        // when
        Map<String, String[]> parameters = sut.getParameterMap();
        sut.getParameterValues("a")[0] = "changed";

        // then
        Asserts.assertEquals(sut.getParts().size(), 2);
        Asserts.assertEquals(
            sut.getPart("file").getSubmittedFileName(),
            "a.txt"
        );
        Asserts.assertEquals(
            String.join(",", parameters.keySet()),
            "q,empty,a,bad"
        );
        Asserts.assertEquals(
            String.join(",", Collections.list(sut.getParameterNames())),
            "q,empty,a,bad"
        );
        Asserts.assertEquals(
            String.join(",", sut.getParameterValues("a")),
            "x y,xin ch\u00e0o"
        );
        Asserts.assertEquals(sut.getParameter("q"), "1");
        Asserts.assertEquals(sut.getParameter("empty"), "");
        Asserts.assertEquals(sut.getParameter("bad"), "%zz");
        Asserts.assertNull(sut.getParameter("file"));
        Asserts.assertNull(sut.getParameterValues("file"));
    }

    @Test
    public void multipartParameterEncodingTest() {
        // given
        BufferedBodyJettyRequest latinSut = newMultipartSut(
            newMultipartRequest(null, "ISO-8859-1"),
            multipartBody("\u00e0"),
            StandardCharsets.ISO_8859_1
        );
        BufferedBodyJettyRequest unknownEncodingSut = newMultipartSut(
            newMultipartRequest(null, "unknown-charset"),
            multipartBody("\u00e0"),
            StandardCharsets.UTF_8
        );

        // when
        // then
        Asserts.assertEquals(latinSut.getParameter("a"), "\u00e0");
        Asserts.assertEquals(unknownEncodingSut.getParameter("a"), "\u00e0");
    }

    @Test
    public void multipartRequestOverConfiguredSizeTest() {
        // given
        HttpServletRequest request = newMultipartRequest(null, null);
        when(request.getAttribute(Request.MULTIPART_CONFIG_ELEMENT)).thenReturn(
            new MultipartConfigElement("", 1024, 10, 0)
        );
        BufferedBodyJettyRequest sut = newMultipartSut(
            request,
            multipartBody("hello"),
            StandardCharsets.UTF_8
        );

        // when
        Throwable e = Asserts.assertThrows(sut::getParameterMap);

        // then
        Asserts.assertEqualsType(e, HttpBadRequestException.class);
        Map<String, String> data = ((HttpBadRequestException) e).getData();
        Asserts.assertEquals(
            data,
            Collections.singletonMap("multipart", "invalid")
        );
        Asserts.assertNotNull(e.getCause());
    }

    @Test
    public void incompleteMultipartRequestTest() {
        // given
        BufferedBodyJettyRequest sut = new BufferedBodyJettyRequest(
            newMultipartRequest(null, null),
            "abc".getBytes(StandardCharsets.UTF_8),
            -1
        );

        // when
        Throwable e = Asserts.assertThrows(() -> sut.getParameter("a"));

        // then
        Asserts.assertEqualsType(e, HttpBadRequestException.class);
        Map<String, String> data = ((HttpBadRequestException) e).getData();
        Asserts.assertEquals(
            data,
            Collections.singletonMap("multipart", "invalid")
        );
        Asserts.assertEqualsType(e.getCause(), IOException.class);
    }

    @Test
    public void getParameterWithEmptyValuesTest() {
        // given
        BufferedBodyJettyRequest sut = newMultipartSut(
            newMultipartRequest(null, null),
            "",
            StandardCharsets.UTF_8
        );
        FieldUtil.setFieldValue(
            sut,
            "multipartParameters",
            Collections.singletonMap("a", new String[0])
        );

        // when
        // then
        Asserts.assertNull(sut.getParameter("a"));
    }

    private static BufferedBodyJettyRequest newMultipartSut(
        HttpServletRequest request,
        String body,
        Charset charset
    ) {
        return new BufferedBodyJettyRequest(
            request,
            body.getBytes(charset),
            -1
        );
    }

    private static HttpServletRequest newMultipartRequest(
        String queryString,
        String encoding
    ) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getQueryString()).thenReturn(queryString);
        when(request.getContentType()).thenReturn(MULTIPART_CONTENT_TYPE);
        when(request.getCharacterEncoding()).thenReturn(encoding);
        return request;
    }

    private static String multipartBody(String value) {
        return "--" + BOUNDARY + "\r\n" +
            "Content-Disposition: form-data; name=\"a\"\r\n\r\n" +
            value + "\r\n" +
            "--" + BOUNDARY + "\r\n" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"a.txt\"\r\n" +
            "Content-Type: text/plain\r\n\r\n" +
            "content\r\n" +
            "--" + BOUNDARY + "--\r\n";
    }
}
