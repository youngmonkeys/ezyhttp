package com.tvd12.ezyhttp.server.core.test.util;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;

import org.testng.annotations.Test;

import com.tvd12.ezyhttp.server.core.util.HttpServletRequests;
import com.tvd12.test.assertion.Asserts;
import com.tvd12.test.base.BaseTest;

public class HttpServletRequestsTest extends BaseTest {

    @Override
    public Class<?> getTestClass() {
        return HttpServletRequests.class;
    }

    @Test
    public void getRequestValueTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);

        // when
        when(request.getAttribute("1")).thenReturn("a");
        when(request.getHeader("2")).thenReturn("b");
        when(request.getParameter("3")).thenReturn("c");

        // then
        Asserts.assertEquals(HttpServletRequests.getRequestValue(request, "1"), "a");
        Asserts.assertEquals(HttpServletRequests.getRequestValue(request, "2"), "b");
        Asserts.assertEquals(HttpServletRequests.getRequestValue(request, "3"), "c");
        Asserts.assertNull(HttpServletRequests.getRequestValue(request, "unknown"));

        verify(request, times(1)).getAttribute("1");
        verify(request, times(1)).getHeader("2");
        verify(request, times(1)).getParameter("3");
        verify(request, times(1)).getCookies();
    }

    @Test
    public void getRequestValueTestWithCookie() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);

        // when
        when(request.getCookies()).thenReturn(new Cookie[]{
            new Cookie("1", ""), new Cookie("2", "b"), new Cookie("3", "c")
        });

        // then
        Asserts.assertEquals(HttpServletRequests.getRequestValue(request, "1"), "");
        Asserts.assertEquals(HttpServletRequests.getRequestValue(request, "2"), "b");
        Asserts.assertEquals(HttpServletRequests.getRequestValue(request, "3"), "c");
        Asserts.assertNull(HttpServletRequests.getRequestValue(request, "unknown"));

        verify(request, times(1)).getAttribute("1");
        verify(request, times(1)).getHeader("2");
        verify(request, times(1)).getParameter("3");
        verify(request, times(4)).getCookies();
    }

    @Test
    public void getRequestValueTestWithoutCookie() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);

        // when
        when(request.getCookies()).thenReturn(new Cookie[]{
            new Cookie("1", ""), new Cookie("2", "b"), new Cookie("3", "c")
        });

        // then
        Asserts.assertNull(HttpServletRequests.getRequestValue(request, "1", false));
        Asserts.assertNull(HttpServletRequests.getRequestValue(request, "2", false));
        Asserts.assertNull(HttpServletRequests.getRequestValue(request, "3", false));
        Asserts.assertNull(HttpServletRequests.getRequestValue(request, "unknown", false));

        verify(request, times(1)).getAttribute("1");
        verify(request, times(1)).getHeader("2");
        verify(request, times(1)).getParameter("3");
        verify(request, times(0)).getCookies();
    }

    @Test
    public void getRequestValueAnywayTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);

        // when
        when(request.getAttribute("1")).thenReturn("a");
        when(request.getHeader("2")).thenReturn("b");
        when(request.getParameter("3")).thenReturn("c");
        when(request.getParameter("a")).thenReturn("d");

        // then
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "1"), "a");
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "2"), "b");
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "3"), "c");
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "A"), "d");
        Asserts.assertNull(HttpServletRequests.getRequestValueAnyway(request, "unknown"));

        verify(request, times(1)).getAttribute("1");
        verify(request, times(1)).getHeader("2");
        verify(request, times(1)).getParameter("3");
        verify(request, times(1)).getParameter("A");
        verify(request, times(1)).getParameter("a");
        verify(request, times(4)).getCookies();
    }

    @Test
    public void getRequestValueAnywayNoCheckCookieTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);

        // when
        when(request.getAttribute("1")).thenReturn("a");
        when(request.getHeader("2")).thenReturn("b");
        when(request.getParameter("3")).thenReturn("c");
        when(request.getParameter("a")).thenReturn("d");
        when(request.getParameter("a")).thenReturn("d");
        when(request.getCookies()).thenReturn(new Cookie[]{
            new Cookie("e", "e1"), new Cookie("f", "f1"), new Cookie("g", "g1")
        });

        // then
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "1", false), "a");
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "2", false), "b");
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "3", false), "c");
        Asserts.assertEquals(HttpServletRequests.getRequestValueAnyway(request, "A", false), "d");
        Asserts.assertNull(HttpServletRequests.getRequestValueAnyway(request, "unknown", false));
        Asserts.assertNull(HttpServletRequests.getRequestValueAnyway(request, "e", false));

        verify(request, times(1)).getAttribute("1");
        verify(request, times(1)).getHeader("2");
        verify(request, times(1)).getParameter("3");
        verify(request, times(1)).getParameter("A");
        verify(request, times(1)).getParameter("a");
        verify(request, times(0)).getCookies();
    }

    @Test
    public void getHeaderOrCookieValueHeaderFirstTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader("a")).thenReturn("header");
        when(request.getCookies()).thenReturn(
            new Cookie[] {new Cookie("a", "cookie")}
        );

        // when
        String actual = HttpServletRequests.getHeaderOrCookieValue(request, "a");

        // then
        Asserts.assertEquals(actual, "header");
    }

    @Test
    public void getHeaderOrCookieValueFollowNameOrderTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader("b")).thenReturn("header");
        when(request.getCookies()).thenReturn(
            new Cookie[] {new Cookie("a", "cookie")}
        );

        // when
        String actual = HttpServletRequests.getHeaderOrCookieValue(
            request,
            "a",
            "b"
        );

        // then
        Asserts.assertEquals(actual, "cookie");
    }

    @Test
    public void getHeaderOrCookieValueSkipBlankTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader("a")).thenReturn("");
        when(request.getHeader("b")).thenReturn(" ");
        when(request.getCookies()).thenReturn(
            new Cookie[] {
                new Cookie("c", "other"),
                new Cookie("b", ""),
                new Cookie("b", "cookie")
            }
        );

        // when
        String actual = HttpServletRequests.getHeaderOrCookieValue(
            request,
            "a",
            "b"
        );

        // then
        Asserts.assertEquals(actual, "cookie");
    }

    @Test
    public void getHeaderOrCookieValueIgnoresOtherSourcesTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameter("a")).thenReturn("parameter");
        when(request.getAttribute("a")).thenReturn("attribute");

        // when
        String actual = HttpServletRequests.getHeaderOrCookieValue(request, "a");

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void getRequestValueAnywayFirstLetterUpperCaseTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader("Token")).thenReturn("header");

        // when
        String actual = HttpServletRequests.getRequestValueAnyway(
            request,
            "TOKEN"
        );

        // then
        Asserts.assertEquals(actual, "header");
    }

    @Test
    public void getRequestValueSourcePriorityTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameter("a")).thenReturn("parameter");
        when(request.getHeader("a")).thenReturn("header");
        when(request.getHeader("b")).thenReturn("header");
        when(request.getAttribute("b")).thenReturn("attribute");
        when(request.getAttribute("c")).thenReturn("attribute");
        when(request.getCookies()).thenReturn(
            new Cookie[] {new Cookie("c", "cookie")}
        );

        // when
        // then
        Asserts.assertEquals(
            HttpServletRequests.getRequestValue(request, "a"),
            "parameter"
        );
        Asserts.assertEquals(
            HttpServletRequests.getRequestValue(request, "b"),
            "header"
        );
        Asserts.assertEquals(
            HttpServletRequests.getRequestValue(request, "c"),
            "attribute"
        );
    }

    @Test
    public void getHeaderOrCookieValueNotFoundInCookiesTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCookies()).thenReturn(
            new Cookie[] {new Cookie("a", ""), new Cookie("b", "cookie")}
        );

        // when
        String actual = HttpServletRequests.getHeaderOrCookieValue(request, "a");

        // then
        Asserts.assertNull(actual);
    }

    @Test
    public void getHeaderOrCookieValueWithoutNamesTest() {
        // given
        HttpServletRequest request = mock(HttpServletRequest.class);

        // when
        String actual = HttpServletRequests.getHeaderOrCookieValue(request);

        // then
        Asserts.assertNull(actual);
    }
}
