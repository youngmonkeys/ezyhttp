package com.tvd12.ezyhttp.server.core.test.response;

import com.tvd12.ezyhttp.server.core.response.SecureCookieHttpServletResponse;
import com.tvd12.test.assertion.Asserts;
import org.testng.annotations.Test;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletResponse;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class SecureCookieHttpServletResponseTest {

    @Test
    public void addCookieTest() {
        // given
        HttpServletResponse response = mock(HttpServletResponse.class);
        Cookie cookie = new Cookie("name", "value");

        // when
        new SecureCookieHttpServletResponse(response).addCookie(cookie);

        // then
        Asserts.assertTrue(cookie.getSecure());
        verify(response).addCookie(cookie);
    }
}
