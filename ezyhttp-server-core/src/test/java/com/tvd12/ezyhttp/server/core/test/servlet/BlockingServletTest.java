package com.tvd12.ezyhttp.server.core.test.servlet;

import static org.mockito.Matchers.any;
import static org.mockito.Matchers.eq;
import static org.mockito.Matchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;

import javax.servlet.AsyncContext;
import javax.servlet.AsyncEvent;
import javax.servlet.AsyncListener;
import javax.servlet.ServletConfig;
import javax.servlet.ServletOutputStream;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.tvd12.test.util.RandomUtil;
import org.mockito.ArgumentCaptor;
import org.testng.annotations.Test;

import com.tvd12.ezyfox.util.EzyWrap;
import com.tvd12.ezyhttp.core.codec.BodySerializer;
import com.tvd12.ezyhttp.core.codec.DataConverters;
import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.core.constant.HttpMethod;
import com.tvd12.ezyhttp.core.constant.StatusCodes;
import com.tvd12.ezyhttp.core.exception.DeserializeValueException;
import com.tvd12.ezyhttp.core.exception.HttpRequestException;
import com.tvd12.ezyhttp.core.response.ResponseEntity;
import com.tvd12.ezyhttp.server.core.annotation.DoGet;
import com.tvd12.ezyhttp.server.core.annotation.RequestArgument;
import com.tvd12.ezyhttp.server.core.annotation.RequestCookie;
import com.tvd12.ezyhttp.server.core.constant.CoreConstants;
import com.tvd12.ezyhttp.server.core.handler.RequestHandler;
import com.tvd12.ezyhttp.server.core.handler.RequestResponseWatcher;
import com.tvd12.ezyhttp.server.core.handler.UncaughtExceptionHandler;
import com.tvd12.ezyhttp.server.core.handler.UnhandledErrorHandler;
import com.tvd12.ezyhttp.server.core.interceptor.RequestInterceptor;
import com.tvd12.ezyhttp.server.core.manager.ComponentManager;
import com.tvd12.ezyhttp.server.core.manager.ExceptionHandlerManager;
import com.tvd12.ezyhttp.server.core.manager.RequestHandlerManager;
import com.tvd12.ezyhttp.server.core.manager.RequestURIManager;
import com.tvd12.ezyhttp.server.core.request.RequestArguments;
import com.tvd12.ezyhttp.server.core.request.RequestURI;
import com.tvd12.ezyhttp.server.core.request.RequestURIMeta;
import com.tvd12.ezyhttp.server.core.response.NoBodyHttpServletResponse;
import com.tvd12.ezyhttp.server.core.servlet.BlockingServlet;
import com.tvd12.ezyhttp.server.core.view.Redirect;
import com.tvd12.ezyhttp.server.core.view.View;
import com.tvd12.ezyhttp.server.core.view.ViewContext;
import com.tvd12.test.assertion.Asserts;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

public class BlockingServletTest {

    private static final int PORT = 8080;
    private static final int MANAGEMENT_POR = 18080;
    private static final RequestController CONTROLLER = new RequestController();

    @Test
    public void doGetTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        RequestResponseWatcher watcher = mock(RequestResponseWatcher.class);
        componentManager.addRequestResponseWatchers(Collections.singletonList(watcher));

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.OK);

        DataConverters dataConverters = componentManager.getDataConverters();
        BodySerializer bodySerializer = dataConverters.getBodySerializer(ContentTypes.APPLICATION_JSON);
        ExResponse responseData = new ExResponse(
            "Hello ParameterValue, HeaderValue, CookieValue"
        );
        verify(outputStream, times(1)).write(bodySerializer.serialize(responseData));

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());
        verify(watcher, times(1)).watchRequest(HttpMethod.GET, request);
        verify(watcher, times(1)).watchResponse(HttpMethod.GET, request, response);

        componentManager.destroy();
    }

    @Test
    public void doGetSecureTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        RequestResponseWatcher watcher = mock(RequestResponseWatcher.class);
        componentManager.addRequestResponseWatchers(Collections.singletonList(watcher));

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        RequestURIMeta uriMeta = RequestURIMeta.builder()
            .management(false)
            .authenticated(true)
            .authenticatable(true)
            .api(true)
            .build();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, uriMeta), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        RequestURIManager requestURIManager = requestHandlerManager.getRequestURIManager();
        Asserts.assertTrue(requestURIManager.isAuthenticatedURI(HttpMethod.GET, "/get"));
        Asserts.assertTrue(requestURIManager.isAuthenticatedURI(HttpMethod.GET, "/get/"));
        Asserts.assertTrue(requestURIManager.isAuthenticatableURI(HttpMethod.GET, "/get"));
        Asserts.assertTrue(requestURIManager.isAuthenticatableURI(HttpMethod.GET, "/get/"));
        Asserts.assertFalse(requestURIManager.isAuthenticatableURI(HttpMethod.GET, "/get/ha"));
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.OK);

        DataConverters dataConverters = componentManager.getDataConverters();
        BodySerializer bodySerializer = dataConverters.getBodySerializer(ContentTypes.APPLICATION_JSON);
        ExResponse responseData = new ExResponse(
            "Hello ParameterValue, HeaderValue, CookieValue"
        );
        verify(outputStream, times(1)).write(bodySerializer.serialize(responseData));

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());
        verify(watcher, times(1)).watchRequest(HttpMethod.GET, request);
        verify(watcher, times(1)).watchResponse(HttpMethod.GET, request, response);

        componentManager.destroy();
    }

    @Test
    public void doGetManagementTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setManagementPort(MANAGEMENT_POR);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(MANAGEMENT_POR);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, true), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();
        verify(request, times(1)).getLocalPort();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.OK);

        DataConverters dataConverters = componentManager.getDataConverters();
        BodySerializer bodySerializer = dataConverters.getBodySerializer(ContentTypes.APPLICATION_JSON);
        ExResponse responseData = new ExResponse(
            "Hello ParameterValue, HeaderValue, CookieValue"
        );
        verify(outputStream, times(1)).write(bodySerializer.serialize(responseData));

        componentManager.destroy();
    }

    @Test
    public void doGetToManagementNotAllow() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setManagementPort(MANAGEMENT_POR);
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.GET, "/management", true),
            mock(RequestHandler.class)
        );

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/management";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();
        verify(request, times(1)).getLocalPort();

        verify(response, times(1)).setStatus(StatusCodes.NOT_FOUND);

        componentManager.destroy();
    }

    @Test
    public void doGetToManagementWithHostHeaderManagementPortNotAllow() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setManagementPort(MANAGEMENT_POR);
        RequestHandler requestHandler = mock(RequestHandler.class);
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.GET, "/management", true),
            requestHandler
        );

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/management";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getServerPort()).thenReturn(MANAGEMENT_POR);
        when(request.getLocalPort()).thenReturn(PORT);

        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getLocalPort();
        verify(request, never()).getServerPort();
        verify(response, times(1)).setStatus(StatusCodes.NOT_FOUND);
        verify(requestHandler, never()).handle(any());

        componentManager.destroy();
    }

    @Test
    public void doGetFromManagement() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setManagementPort(MANAGEMENT_POR);
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.GET, "/get", false),
            mock(RequestHandler.class)
        );

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(MANAGEMENT_POR);

        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);

        componentManager.destroy();
    }

    @Test
    public void doGetFromManagementButExpose() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setManagementPort(MANAGEMENT_POR);
        componentManager.setExposeManagementURIs(true);
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.GET, "/management", true),
            mock(RequestHandler.class)
        );

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/management";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(MANAGEMENT_POR);

        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);

        Asserts.assertEquals(componentManager.getServerPort(), PORT);

        componentManager.destroy();
    }

    @Test
    public void requestHandlerNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get-handler-null";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.NOT_FOUND);

        verify(outputStream, times(1)).write("uri /get-handler-null not found".getBytes());
        verify(response, times(1)).setContentType("text/plain; charset=UTF-8");
        verify(response, times(1)).setHeader("X-Content-Type-Options", "nosniff");

        componentManager.destroy();
    }

    @Test
    public void requestHandlerNullAndHasErrorHandler() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);

        UnhandledErrorHandler unhandledErrorHandler = mock(UnhandledErrorHandler.class);
        ResponseEntity responseEntity = ResponseEntity.ok();
        when(
            unhandledErrorHandler.handleError(
                HttpMethod.GET,
                request,
                response,
                HttpServletResponse.SC_NOT_FOUND,
                null
            )
        ).thenReturn(responseEntity);
        componentManager.setUnhandledErrorHandler(Collections.singletonList(unhandledErrorHandler));

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get-handler-null";

        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);

        componentManager.destroy();
    }

    @Test
    public void requestHandlerEmpty() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.POST, requestURI, false), requestHandler);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.METHOD_NOT_ALLOWED);

        verify(outputStream, times(1)).write("method GET not allowed".getBytes());

        componentManager.destroy();
    }

    @Test
    public void requestHandlerEmptyAndHasErrorHandler() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);

        UnhandledErrorHandler unhandledErrorHandler = mock(UnhandledErrorHandler.class);
        ResponseEntity responseEntity = ResponseEntity.ok();
        when(
            unhandledErrorHandler.handleError(
                HttpMethod.GET,
                request,
                response,
                HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                null
            )
        ).thenReturn(responseEntity);
        componentManager.setUnhandledErrorHandler(Collections.singletonList(unhandledErrorHandler));


        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.POST, requestURI, false), requestHandler);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);

        componentManager.destroy();
    }

    @Test
    public void requestHandlerEmptyWithErrorHandlerButDataNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);

        UnhandledErrorHandler unhandledErrorHandler = mock(UnhandledErrorHandler.class);
        when(
            unhandledErrorHandler.handleError(
                HttpMethod.GET,
                request,
                response,
                HttpServletResponse.SC_NOT_FOUND,
                null
            )
        ).thenReturn(null);
        componentManager.setUnhandledErrorHandler(Collections.singletonList(unhandledErrorHandler));

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.POST, requestURI, false), requestHandler);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.METHOD_NOT_ALLOWED);

        verify(outputStream, times(1)).write("method GET not allowed".getBytes());

        componentManager.destroy();
    }

    @Test
    public void requestHandlerEmptyAndHasErrorHandlerButException() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);

        UnhandledErrorHandler unhandledErrorHandler = mock(UnhandledErrorHandler.class);
        ResponseEntity responseEntity = ResponseEntity.ok();
        when(
            unhandledErrorHandler.handleError(
                HttpMethod.GET,
                request,
                response,
                HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                null
            )
        ).thenReturn(responseEntity);
        componentManager.setUnhandledErrorHandler(Collections.singletonList(unhandledErrorHandler));


        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);
        doThrow(
            new IllegalStateException("just test")
        ).when(response).setStatus(StatusCodes.OK);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.POST, requestURI, false), requestHandler);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(2)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);
        verify(response, times(1)).setStatus(StatusCodes.INTERNAL_SERVER_ERROR);

        componentManager.destroy();
    }

    @Test
    public void doGetNotAcceptable() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);

        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(false);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.NOT_ACCEPTABLE);

        verify(interceptor, times(1)).preHandle(any(), any());

        componentManager.destroy();
    }

    @Test
    public void doGetResponseContentTypeNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        AsyncContext asyncContext = mock(AsyncContext.class);
        when(request.startAsync(request, response)).thenReturn(asyncContext);
        when(request.isAsyncStarted()).thenReturn(true);
        EzyWrap<AsyncListener> asyncListener = new EzyWrap<>();
        doAnswer(it -> {
            asyncListener.setValue(it.getArgumentAt(0, AsyncListener.class));
            return null;
        }).when(asyncContext).addListener(any(AsyncListener.class));

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandlerContentTypeNull requestHandler = new GetRequestHandlerContentTypeNull();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        // when
        sut.service(request, response);
        asyncListener.getValue().onComplete(new AsyncEvent(asyncContext));

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();
        verify(asyncContext, times(1)).addListener(any(AsyncListener.class));

        componentManager.destroy();
    }

    @Test
    public void doGetResponseContentTypeNullAndPostHandleRequestError() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        int defaultAsyncTimeout = RandomUtil.randomSmallInt() + 1;
        componentManager.setAsyncDefaultTimeout(defaultAsyncTimeout);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        AsyncContext asyncContext = mock(AsyncContext.class);
        when(request.startAsync(request, response)).thenReturn(asyncContext);
        when(request.isAsyncStarted()).thenReturn(true);
        EzyWrap<AsyncListener> asyncListener = new EzyWrap<>();
        doAnswer(it -> {
            asyncListener.setValue(it.getArgumentAt(0, AsyncListener.class));
            return null;
        }).when(asyncContext).addListener(any(AsyncListener.class));

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandlerContentTypeNull requestHandler = new GetRequestHandlerContentTypeNull();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        // when
        sut.service(request, response);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        doThrow(IllegalStateException.class).when(interceptor).postHandle(any(), any());
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));
        asyncListener.getValue().onComplete(new AsyncEvent(asyncContext));

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(2)).getRequestURI();
        verify(asyncContext, times(1)).addListener(any(AsyncListener.class));
        verify(asyncContext, times(1)).setTimeout(defaultAsyncTimeout);

        componentManager.destroy();
    }

    @Test
    public void responseDataIsNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestDataNullHandler requestHandler = new GetRequestDataNullHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);

        componentManager.destroy();
    }

    @Test
    public void getRequestDeserializeValueException() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestDeserializeValueExceptionHandler requestHandler = new GetRequestDeserializeValueExceptionHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.BAD_REQUEST);

        componentManager.destroy();
    }

    @Test
    public void getRequestHttpRequestExceptionDataNotNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHttpRequestExceptionnHandler requestHandler = new GetRequestHttpRequestExceptionnHandler("hello");
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.BAD_REQUEST);

        componentManager.destroy();
    }

    @Test
    public void getRequestHttpRequestExceptionDataNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHttpRequestExceptionnHandler requestHandler = new GetRequestHttpRequestExceptionnHandler(null);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.BAD_REQUEST);

        componentManager.destroy();
    }

    @Test
    public void getRequestUnknownExceptionContentTypeIsNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        ExceptionHandlerManager exceptionHandlerManager = componentManager.getExceptionHandlerManager();
        ExExceptionHandler exceptionHandler = new ExExceptionHandler("hello", null);
        exceptionHandlerManager.addUncaughtExceptionHandler(IllegalStateException.class, exceptionHandler);


        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestUnknownExceptionnHandler requestHandler = new GetRequestUnknownExceptionnHandler(null);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.BAD_REQUEST);

        componentManager.destroy();
    }

    @Test
    public void getRequestUnknownExceptionResultIsNull() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        ExceptionHandlerManager exceptionHandlerManager = componentManager.getExceptionHandlerManager();
        ExExceptionHandler exceptionHandler = new ExExceptionHandler(null, null);
        exceptionHandlerManager.addUncaughtExceptionHandler(IllegalStateException.class, exceptionHandler);


        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestUnknownExceptionnHandler requestHandler = new GetRequestUnknownExceptionnHandler(null);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(2)).setStatus(StatusCodes.BAD_REQUEST);

        componentManager.destroy();
    }

    @Test
    public void getRequestUnknownExceptionError() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        ExceptionHandlerManager exceptionHandlerManager = componentManager.getExceptionHandlerManager();
        ExExceptionHandler exceptionHandler = new ExExceptionHandler("", null);
        exceptionHandlerManager.addUncaughtExceptionHandler(IllegalStateException.class, exceptionHandler);


        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestUnknownExceptionnHandler requestHandler = new GetRequestUnknownExceptionnHandler(null);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(2)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.BAD_REQUEST);
        verify(response, times(1)).setStatus(StatusCodes.INTERNAL_SERVER_ERROR);

        componentManager.destroy();
    }

    @Test
    public void getRequestUnknownExceptionNoHandler() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        ExceptionHandlerManager exceptionHandlerManager = componentManager.getExceptionHandlerManager();
        exceptionHandlerManager.destroy();


        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestUnknownExceptionnHandler requestHandler = new GetRequestUnknownExceptionnHandler(null);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(2)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.INTERNAL_SERVER_ERROR);

        componentManager.destroy();
    }

    @Test
    public void doPostTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/post";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.POST.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{
                new Cookie("cookie", "CookieValue"),
                new Cookie(CoreConstants.COOKIE_REDIRECT_ATTRIBUTES_NAME, "{}")
            }
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        PostRequestHandler requestHandler = new PostRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.POST, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).getContentType();
        verify(response, times(1)).getOutputStream();
        verify(response, times(1)).setStatus(StatusCodes.OK);

        DataConverters dataConverters = componentManager.getDataConverters();
        BodySerializer bodySerializer = dataConverters.getBodySerializer(ContentTypes.APPLICATION_JSON);
        ExResponse responseData = new ExResponse(
            "Hello ParameterValue, HeaderValue, CookieValue"
        );
        verify(outputStream, times(1)).write(bodySerializer.serialize(responseData));

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());

        componentManager.destroy();
    }

    @Test
    public void doPutTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/put";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.PUT.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        PutRequestHandler requestHandler = new PutRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.PUT, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).sendRedirect("/home");

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());

        componentManager.destroy();
    }

    @Test
    public void doPutWithSpaceTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/put%20with%20space";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.PUT.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        PutRequestHandler requestHandler = new PutRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.PUT, "/put with space", false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).sendRedirect("/home");

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());

        componentManager.destroy();
    }

    @Test
    public void doPutWithRedirectTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/put-with-redirect-attributes";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.PUT.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        PutWithRedirectAttributesRequestHandler requestHandler =
            new PutWithRedirectAttributesRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.PUT, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).sendRedirect("/home");
        verify(response, times(1)).addHeader(
            eq("Set-Cookie"),
            startsWith(CoreConstants.COOKIE_REDIRECT_ATTRIBUTES_NAME + "=")
        );

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());

        componentManager.destroy();
    }

    @Test
    public void doDeleteTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        ViewContext viewContext = mock(ViewContext.class);
        componentManager.setViewContext(viewContext);

        ServletConfig servletConfig = mock(ServletConfig.class);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init(servletConfig);
        sut.init();

        String requestURI = "/delete";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.DELETE.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        DeleteRequestHandler requestHandler = new DeleteRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.DELETE, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());
        verify(viewContext, times(1)).render(any(), any(), any(), any());

        componentManager.destroy();
    }

    @Test
    public void doDeleteButViewContextIsNullTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setViewContext(null);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/delete";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.DELETE.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        DeleteRequestHandler requestHandler = new DeleteRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.DELETE, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(2)).getRequestURI();

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());

        componentManager.destroy();
    }

    @Test
    public void doGetButResponseBodyIsNullTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get-no-body";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetNoBodyRequestHandler requestHandler = new GetNoBodyRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(request, times(1)).getMethod();
        verify(request, times(1)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());

        componentManager.destroy();
    }

    @Test
    public void doHeadTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        RequestResponseWatcher watcher = mock(RequestResponseWatcher.class);
        componentManager.addRequestResponseWatchers(Collections.singletonList(watcher));

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/head";
        HttpServletRequest request = newHeadRequest(requestURI, PORT);

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        HeadRequestHandler requestHandler = new HeadRequestHandler(requestURI);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.HEAD, requestURI, false), requestHandler);

        RequestInterceptor interceptor = mock(RequestInterceptor.class);
        when(interceptor.preHandle(any(), any())).thenReturn(true);
        componentManager.getInterceptorManager().addRequestInterceptors(Collections.singletonList(interceptor));

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        Asserts.assertTrue(requestHandler.handledResponse instanceof NoBodyHttpServletResponse);

        verify(request, times(1)).getMethod();
        verify(request, times(2)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);
        verify(response, times(1)).addHeader("X-Total", "10");
        verify(response, never()).getOutputStream();
        verify(outputStream, never()).write(any(byte[].class));

        verify(interceptor, times(1)).preHandle(any(), any());
        verify(interceptor, times(1)).postHandle(any(), any());
        verify(watcher, times(1)).watchRequest(HttpMethod.HEAD, request);
        verify(watcher, times(1)).watchResponse(
            eq(HttpMethod.HEAD),
            eq(request),
            any(NoBodyHttpServletResponse.class)
        );
        verify(watcher, never()).watchRequest(HttpMethod.GET, request);

        componentManager.destroy();
    }

    @Test
    public void doHeadWithEncodedURITest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String handlerURI = "/head/hello world";
        HttpServletRequest request = newHeadRequest("/head/hello%20world", PORT);

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        HeadRequestHandler requestHandler = new HeadRequestHandler(handlerURI);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.HEAD, handlerURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        Asserts.assertTrue(requestHandler.handledResponse instanceof NoBodyHttpServletResponse);

        verify(request, times(2)).getRequestURI();

        verify(response, times(1)).setStatus(StatusCodes.OK);
        verify(response, times(1)).addHeader("X-Total", "10");
        verify(response, never()).getOutputStream();
        verify(outputStream, never()).write(any(byte[].class));

        componentManager.destroy();
    }

    @Test
    public void doHeadManagementTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setManagementPort(MANAGEMENT_POR);

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/head";
        HttpServletRequest request = newHeadRequest(requestURI, MANAGEMENT_POR);

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        HeadRequestHandler requestHandler = new HeadRequestHandler(requestURI);
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.HEAD, requestURI, true), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        Asserts.assertTrue(requestHandler.handledResponse instanceof NoBodyHttpServletResponse);

        verify(request, times(1)).getLocalPort();

        verify(response, times(1)).setStatus(StatusCodes.OK);
        verify(response, times(1)).addHeader("X-Total", "10");
        verify(response, never()).getOutputStream();
        verify(outputStream, never()).write(any(byte[].class));

        componentManager.destroy();
    }

    @Test
    public void doHeadFallbackToGetHandlerTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        RequestResponseWatcher watcher = mock(RequestResponseWatcher.class);
        componentManager.addRequestResponseWatchers(Collections.singletonList(watcher));

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        String requestURI = "/get";

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.HEAD.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.getParameterNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("param"))
        );
        when(request.getParameter("param")).thenReturn("ParameterValue");
        when(request.getParameterValues("param")).thenReturn(new String[]{"ParameterValue"});

        when(request.getHeaderNames()).thenReturn(
            Collections.enumeration(Collections.singletonList("header"))
        );
        when(request.getHeader("header")).thenReturn("HeaderValue");

        when(request.getCookies()).thenReturn(
            new Cookie[]{new Cookie("cookie", "CookieValue")}
        );

        RequestHandlerManager requestHandlerManager = componentManager.getRequestHandlerManager();
        GetRequestHandler requestHandler = new GetRequestHandler();
        requestHandlerManager.addHandler(new RequestURI(HttpMethod.GET, requestURI, false), requestHandler);

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getContentType()).thenReturn(ContentTypes.APPLICATION_JSON);

        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(response, times(1)).setStatus(StatusCodes.OK);
        verify(response, never()).getOutputStream();
        verify(outputStream, never()).write(any(byte[].class));

        verify(watcher, times(1)).watchRequest(HttpMethod.GET, request);
        verify(watcher, never()).watchRequest(HttpMethod.HEAD, request);

        componentManager.destroy();
    }

    @Test
    public void doHeadNotFoundTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);

        RequestResponseWatcher watcher = mock(RequestResponseWatcher.class);
        componentManager.addRequestResponseWatchers(Collections.singletonList(watcher));

        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        HttpServletRequest request = newHeadRequest("/not%20found", PORT);

        HttpServletResponse response = mock(HttpServletResponse.class);
        ServletOutputStream outputStream = mock(ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(outputStream);

        // when
        sut.service(request, response);

        // then
        verify(response, times(1)).setStatus(StatusCodes.NOT_FOUND);
        verify(response, never()).getOutputStream();
        verify(outputStream, never()).write(any(byte[].class));

        verify(watcher, times(1)).watchRequest(HttpMethod.GET, request);
        verify(watcher, never()).watchRequest(HttpMethod.HEAD, request);

        componentManager.destroy();
    }

    private static HttpServletRequest newHeadRequest(String requestURI, int port) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.HEAD.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(port);
        when(request.getCookies()).thenReturn(new Cookie[0]);
        return request;
    }

    @AllArgsConstructor
    public static class ExExceptionHandler implements UncaughtExceptionHandler {

        private final Object data;
        private final String contentType;

        @Override
        public Object handleException(RequestArguments arguments, Exception exception) {
            arguments.getResponse().setStatus(StatusCodes.BAD_REQUEST);
            if (data == "")
                throw new IllegalArgumentException("data can not be null");
            return data;
        }

        @Override
        public String getResponseContentType() {
            return contentType;
        }
    }

    @AllArgsConstructor
    public static class GetRequestUnknownExceptionnHandler implements RequestHandler {

        private final String contentType;

        @Override
        public Object handle(RequestArguments arguments) {
            throw new IllegalStateException("just test");
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return "/get";
        }

        @Override
        public String getResponseContentType() {
            return contentType;
        }
    }

    @AllArgsConstructor
    public static class GetRequestHttpRequestExceptionnHandler implements RequestHandler {

        private final Object data;
        private final String contentType;

        public GetRequestHttpRequestExceptionnHandler(Object data) {
            this(data, ContentTypes.APPLICATION_JSON);
        }

        @Override
        public Object handle(RequestArguments arguments) {
            throw new HttpRequestException(StatusCodes.BAD_REQUEST, data);
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return "/get";
        }

        @Override
        public String getResponseContentType() {
            return contentType;
        }
    }

    public static class GetRequestDeserializeValueExceptionHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) throws Exception {
            throw new DeserializeValueException("test", "test", String.class, new Exception("just test"));
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return "/get";
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class GetRequestDataNullHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return null;
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return "/get";
        }

        @Override
        public String getResponseContentType() {
            return null;
        }
    }


    public static class GetRequestHandlerContentTypeNull implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return ResponseEntity.ASYNC;
        }

        @Override
        public boolean isAsync() {
            return true;
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return "/get";
        }

        @Override
        public String getResponseContentType() {
            return null;
        }
    }

    public static class GetRequestHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return CONTROLLER.doGet(
                arguments.getRequest(),
                arguments.getResponse(),
                arguments.getParameter(0),
                arguments.getHeader(0),
                arguments.getCookieValue(0)
            );
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return "/get";
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class GetNoBodyRequestHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return CONTROLLER.doGetNoBody(
                arguments.getRequest(),
                arguments.getResponse(),
                arguments.getParameter(0),
                arguments.getHeader(0),
                arguments.getCookieValue(0)
            );
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.GET;
        }

        @Override
        public String getRequestURI() {
            return "/get-no-body";
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class PostRequestHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return CONTROLLER.doPost(
                arguments.getRequest(),
                arguments.getResponse(),
                arguments.getParameter(0),
                arguments.getHeader(0),
                arguments.getCookieValue(0)
            );
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.POST;
        }

        @Override
        public String getRequestURI() {
            return "/post";
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class PutRequestHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return CONTROLLER.doPut(
                arguments.getRequest(),
                arguments.getResponse(),
                arguments.getParameter(0),
                arguments.getHeader(0),
                arguments.getCookieValue(0)
            );
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.PUT;
        }

        @Override
        public String getRequestURI() {
            return "/put";
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class PutWithRedirectAttributesRequestHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return CONTROLLER.doPutWithRedirectAttributes(
                arguments.getRequest(),
                arguments.getResponse(),
                arguments.getParameter(0),
                arguments.getHeader(0),
                arguments.getCookieValue(0)
            );
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.PUT;
        }

        @Override
        public String getRequestURI() {
            return "/put";
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class DeleteRequestHandler implements RequestHandler {

        @Override
        public Object handle(RequestArguments arguments) {
            return CONTROLLER.doDelete(
                arguments.getRequest(),
                arguments.getResponse(),
                arguments.getParameter(0),
                arguments.getHeader(0),
                arguments.getCookieValue(0)
            );
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.DELETE;
        }

        @Override
        public String getRequestURI() {
            return "/delete";
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class HeadRequestHandler implements RequestHandler {

        private final String requestURI;
        private HttpServletResponse handledResponse;

        public HeadRequestHandler(String requestURI) {
            this.requestURI = requestURI;
        }

        @Override
        public Object handle(RequestArguments arguments) {
            handledResponse = arguments.getResponse();
            return ResponseEntity.builder()
                .status(StatusCodes.OK)
                .header("X-Total", "10")
                .body(new ExResponse("Hello"))
                .build();
        }

        @Override
        public HttpMethod getMethod() {
            return HttpMethod.HEAD;
        }

        @Override
        public String getRequestURI() {
            return requestURI;
        }

        @Override
        public String getResponseContentType() {
            return ContentTypes.APPLICATION_JSON;
        }
    }

    public static class RequestController {

        @DoGet("/get")
        public ExResponse doGet(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestArgument("param") String param,
            @RequestArgument("header") String header,
            @RequestCookie("cookie") String cookie) {
            return new ExResponse("Hello " + param + ", " + header + ", " + cookie);
        }

        @DoGet("/get-no-body")
        public ResponseEntity doGetNoBody(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestArgument("param") String param,
            @RequestArgument("header") String header,
            @RequestCookie("cookie") String cookie) {
            return ResponseEntity.ok(null);
        }

        @DoGet("/post")
        public ResponseEntity doPost(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestArgument("param") String param,
            @RequestArgument("header") String header,
            @RequestCookie("cookie") String cookie) {
            return ResponseEntity.builder()
                .header("foo", "bar")
                .body(new ExResponse("Hello " + param + ", " + header + ", " + cookie))
                .build();
        }

        @DoGet("/put")
        public Redirect doPut(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestArgument("param") String param,
            @RequestArgument("header") String header,
            @RequestCookie("cookie") String cookie) {
            return Redirect.builder()
                .addCookie("foo", "bar")
                .addHeader("hello", "world")
                .uri("/home")
                .build();
        }

        @DoGet("/put with space")
        public Redirect doPutWithSpace(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestArgument("param") String param,
            @RequestArgument("header") String header,
            @RequestCookie("cookie") String cookie) {
            return Redirect.builder()
                .addCookie("foo", "bar")
                .addHeader("hello", "world")
                .uri("/home")
                .build();
        }

        @DoGet("/put-with-redirect-attributes")
        public Redirect doPutWithRedirectAttributes(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestArgument("param") String param,
            @RequestArgument("header") String header,
            @RequestCookie("cookie") String cookie) {
            return Redirect.builder()
                .addCookie("foo", "bar")
                .addHeader("hello", "world")
                .uri("/home")
                .addAttribute("error", Collections.singletonMap("hello", "world"))
                .addAttributes(Collections.singletonMap("foo", "bar"))
                .build();
        }

        @DoGet("/delete")
        public View doDelete(
            HttpServletRequest request,
            HttpServletResponse response,
            @RequestArgument("param") String param,
            @RequestArgument("header") String header,
            @RequestCookie("cookie") String cookie) {
            return View.builder()
                .addCookie("foo", "bar")
                .addHeader("hello", "world")
                .addVariable("one", "1")
                .addVariables(Collections.singletonMap("two", "2"))
                .template("/home")
                .build();
        }
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ExRequest {
        private String who;
    }

    @Data
    @ToString
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ExResponse {
        private String message;
    }

    @Test
    public void doTraceTest() throws Exception {
        // given
        ComponentManager componentManager = new ComponentManager();
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("TRACE");
        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        verify(response, times(1)).setStatus(
            HttpServletResponse.SC_METHOD_NOT_ALLOWED
        );
        verify(response, times(0)).getOutputStream();
        componentManager.destroy();
    }

    @Test
    public void addSecureCookieWhenRequestIsSecureTest() throws Exception {
        Asserts.assertTrue(redirectAndGetCookie(true, true).getSecure());
    }

    @Test
    public void notAddSecureCookieWhenRequestIsNotSecureTest() throws Exception {
        Asserts.assertFalse(redirectAndGetCookie(true, false).getSecure());
    }

    @Test
    public void notAddSecureCookieWhenSecureCookieDisabledTest() throws Exception {
        Asserts.assertFalse(redirectAndGetCookie(false, true).getSecure());
    }

    private Cookie redirectAndGetCookie(
        boolean secureCookieEnable,
        boolean secureRequest
    ) throws Exception {
        // given
        String requestURI = "/redirect";
        ComponentManager componentManager = new ComponentManager();
        componentManager.setServerPort(PORT);
        componentManager.setSecureCookieEnable(secureCookieEnable);

        RequestHandler requestHandler = mock(RequestHandler.class);
        when(requestHandler.handle(any())).thenReturn(
            Redirect.builder()
                .uri("/home")
                .addCookie("foo", "bar")
                .build()
        );
        componentManager.getRequestHandlerManager().addHandler(
            new RequestURI(HttpMethod.GET, requestURI, false),
            requestHandler
        );
        BlockingServlet sut = new BlockingServlet(componentManager);
        sut.init();

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn(HttpMethod.GET.toString());
        when(request.getRequestURI()).thenReturn(requestURI);
        when(request.getLocalPort()).thenReturn(PORT);
        when(request.isSecure()).thenReturn(secureRequest);
        when(request.getParameterNames()).thenReturn(Collections.emptyEnumeration());
        when(request.getHeaderNames()).thenReturn(Collections.emptyEnumeration());
        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        sut.service(request, response);

        // then
        ArgumentCaptor<Cookie> cookieCaptor = ArgumentCaptor.forClass(Cookie.class);
        verify(response, times(1)).addCookie(cookieCaptor.capture());
        verify(response, times(1)).sendRedirect("/home");
        componentManager.destroy();
        Cookie cookie = cookieCaptor.getValue();
        Asserts.assertEquals(cookie.getName(), "foo");
        return cookie;
    }
}
