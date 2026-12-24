package com.tvd12.ezyhttp.server.jetty.test.forwarded;

import com.tvd12.ezyhttp.server.core.annotation.Controller;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;

import javax.servlet.http.HttpServletRequest;

@Controller("/forwarded")
public class ForwardedController {

    @DoGet("/info")
    public String info(HttpServletRequest request) {
        return request.getRemoteAddr() + "|" +
            request.getScheme() + "|" +
            request.getServerName();
    }
}
