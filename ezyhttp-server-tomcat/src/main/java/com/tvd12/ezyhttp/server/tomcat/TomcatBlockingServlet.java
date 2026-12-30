package com.tvd12.ezyhttp.server.tomcat;

import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.core.request.BufferedBodyHttpServletRequest;
import com.tvd12.ezyhttp.server.core.servlet.BlockingServlet;
import lombok.Setter;

import javax.servlet.http.HttpServletRequest;

public class TomcatBlockingServlet extends BlockingServlet {
    private static final long serialVersionUID = 1321397014207226911L;

    @Setter
    private transient int maxRequestParameterCount = -1;

    public TomcatBlockingServlet(ComponentManager componentManager) {
        super(componentManager);
    }

    @Override
    protected HttpServletRequest newBufferedBodyRequest(
        HttpServletRequest request,
        byte[] body
    ) {
        return new BufferedBodyHttpServletRequest(
            request,
            body,
            maxRequestParameterCount
        );
    }
}
