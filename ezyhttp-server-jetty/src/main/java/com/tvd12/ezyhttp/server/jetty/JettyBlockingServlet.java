package com.tvd12.ezyhttp.server.jetty;

import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import com.tvd12.ezyhttp.server.core.servlet.BlockingServlet;
import lombok.Setter;

import javax.servlet.http.HttpServletRequest;

public class JettyBlockingServlet extends BlockingServlet {
    private static final long serialVersionUID = 1321397014207226911L;

    @Setter
    private transient int maxRequestParameterCount = -1;

    public JettyBlockingServlet(ComponentManager componentManager) {
        super(componentManager);
    }

    @Override
    protected boolean isNonBlockingBodyReadable(
        HttpServletRequest request,
        RequestArguments arguments
    ) {
        return isBodyBufferable(request, arguments);
    }

    @Override
    protected HttpServletRequest newBufferedBodyRequest(
        HttpServletRequest request,
        byte[] body
    ) {
        return new BufferedBodyJettyRequest(
            request,
            body,
            maxRequestParameterCount
        );
    }
}
