package com.tvd12.ezyhttp.server.core.test.request;

import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.server.core.request.DeferredFormHttpServletRequest;
import com.tvd12.test.assertion.Asserts;
import org.testng.annotations.Test;

import javax.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class DeferredFormHttpServletRequestTest {

    @Test
    public void isFormUrlEncodedRequestTest() {
        // given
        // when
        // then
        Asserts.assertTrue(isFormUrlEncodedRequest(
            ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED
        ));
        Asserts.assertTrue(isFormUrlEncodedRequest(
            "Application/X-WWW-Form-Urlencoded ; charset=UTF-8"
        ));
        Asserts.assertFalse(isFormUrlEncodedRequest(
            ContentTypes.APPLICATION_JSON
        ));
        Asserts.assertFalse(isFormUrlEncodedRequest(null));
    }

    @Test
    public void getQueryParametersBeforeContentAccessTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getQueryString()).thenReturn(
            "a=1&&a=x%20y&=ignored&b&c=%zz"
        );
        DeferredFormHttpServletRequest sut =
            new DeferredFormHttpServletRequest(request);

        // when
        Map<String, String[]> parameters = sut.getParameterMap();
        sut.getParameterValues("a")[0] = "changed";

        // then
        Asserts.assertFalse(sut.isContentAccessible());
        Asserts.assertEquals(
            String.join(",", parameters.keySet()),
            "a,b,c"
        );
        Asserts.assertEquals(
            String.join(",", Collections.list(sut.getParameterNames())),
            "a,b,c"
        );
        Asserts.assertEquals(
            String.join(",", sut.getParameterValues("a")),
            "1,x y"
        );
        Asserts.assertEquals(sut.getParameter("a"), "1");
        Asserts.assertEquals(sut.getParameter("b"), "");
        Asserts.assertEquals(sut.getParameter("c"), "%zz");
        Asserts.assertNull(sut.getParameter("unknown"));
        Asserts.assertNull(sut.getParameterValues("unknown"));
        verify(request, never()).getParameterMap();
        verify(request, never()).getParameterNames();
        verify(request, never()).getParameter("a");
        verify(request, never()).getParameterValues("a");
    }

    @Test
    public void getParametersWithoutQueryStringTest() {
        // given
        DeferredFormHttpServletRequest sut =
            new DeferredFormHttpServletRequest(mock(HttpServletRequest.class));

        // when
        // then
        Asserts.assertTrue(sut.getParameterMap().isEmpty());
    }

    @Test
    public void getParametersAfterContentAccessTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        String[] values = new String[] {"form"};
        Map<String, String[]> parameters = Collections.singletonMap("a", values);
        Enumeration<String> names = Collections.enumeration(
            parameters.keySet()
        );
        when(request.getQueryString()).thenReturn("a=query");
        when(request.getParameter("a")).thenReturn("form");
        when(request.getParameterNames()).thenReturn(names);
        when(request.getParameterValues("a")).thenReturn(values);
        when(request.getParameterMap()).thenReturn(parameters);
        DeferredFormHttpServletRequest sut =
            new DeferredFormHttpServletRequest(request);

        // when
        sut.allowContentAccess();

        // then
        Asserts.assertTrue(sut.isContentAccessible());
        Asserts.assertEquals(sut.getParameter("a"), "form");
        Asserts.assertTrue(sut.getParameterNames() == names);
        Asserts.assertTrue(sut.getParameterValues("a") == values);
        Asserts.assertTrue(sut.getParameterMap() == parameters);
    }

    private static boolean isFormUrlEncodedRequest(String contentType) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getContentType()).thenReturn(contentType);
        return DeferredFormHttpServletRequest.isFormUrlEncodedRequest(request);
    }
}
