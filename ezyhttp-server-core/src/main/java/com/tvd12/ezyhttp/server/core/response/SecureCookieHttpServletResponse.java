package com.tvd12.ezyhttp.server.core.response;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

public class SecureCookieHttpServletResponse
    extends HttpServletResponseWrapper {

    public SecureCookieHttpServletResponse(
        HttpServletResponse response
    ) {
        super(response);
    }

    @Override
    public void addCookie(Cookie cookie) {
        cookie.setSecure(true);
        super.addCookie(cookie);
    }
}
