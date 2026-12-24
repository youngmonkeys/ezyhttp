package com.tvd12.ezyhttp.server.jetty.test.forwarded;

import com.tvd12.ezyhttp.server.jetty.TrustedProxyForwardedRequestCustomizer;
import com.tvd12.test.assertion.Asserts;
import org.eclipse.jetty.server.Connector;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.Request;
import org.testng.annotations.Test;

import java.net.InetSocketAddress;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TrustedProxyForwardedRequestCustomizerTest {

    @Test
    public void defaultTrustedProxiesTest() {
        // given
        TrustedProxyForwardedRequestCustomizer sut =
            new TrustedProxyForwardedRequestCustomizer();

        // when
        // then
        Asserts.assertTrue(sut.isTrustedProxy(address("127.0.0.1")));
        Asserts.assertTrue(sut.isTrustedProxy(address("10.1.2.3")));
        Asserts.assertTrue(sut.isTrustedProxy(address("172.16.0.1")));
        Asserts.assertTrue(sut.isTrustedProxy(address("172.31.255.1")));
        Asserts.assertTrue(sut.isTrustedProxy(address("192.168.1.10")));
        Asserts.assertTrue(sut.isTrustedProxy(address("169.254.1.1")));
        Asserts.assertTrue(sut.isTrustedProxy(address("::1")));
        Asserts.assertTrue(sut.isTrustedProxy(address("fe80::1")));
        Asserts.assertTrue(sut.isTrustedProxy(address("fd12:3456::1")));
        Asserts.assertTrue(sut.isTrustedProxy(address("::ffff:10.0.0.1")));
    }

    @Test
    public void defaultUntrustedProxiesTest() {
        // given
        TrustedProxyForwardedRequestCustomizer sut =
            new TrustedProxyForwardedRequestCustomizer(" ");

        // when
        // then
        Asserts.assertFalse(sut.isTrustedProxy(address("8.8.8.8")));
        Asserts.assertFalse(sut.isTrustedProxy(address("172.32.0.1")));
        Asserts.assertFalse(sut.isTrustedProxy(address("172.15.0.1")));
        Asserts.assertFalse(sut.isTrustedProxy(address("2001:4860:4860::8888")));
        Asserts.assertFalse(sut.isTrustedProxy(null));
        Asserts.assertFalse(
            sut.isTrustedProxy(InetSocketAddress.createUnresolved("proxy", 80))
        );
    }

    @Test
    public void customTrustedProxiesTest() {
        // given
        TrustedProxyForwardedRequestCustomizer sut =
            new TrustedProxyForwardedRequestCustomizer(
                "203\\.0\\.113\\.\\d{1,3}"
            );

        // when
        // then
        Asserts.assertTrue(sut.isTrustedProxy(address("203.0.113.7")));
        Asserts.assertFalse(sut.isTrustedProxy(address("127.0.0.1")));
        Asserts.assertFalse(sut.isTrustedProxy(address("10.0.0.1")));
        Asserts.assertFalse(sut.isTrustedProxy(address("203.0.114.7")));
    }

    @Test
    public void customizeFromUntrustedProxyTest() {
        // given
        TrustedProxyForwardedRequestCustomizer sut =
            new TrustedProxyForwardedRequestCustomizer();
        Request request = mock(Request.class);
        when(request.getRemoteInetSocketAddress())
            .thenReturn(address("8.8.8.8"));

        // when
        sut.customize(
            mock(Connector.class),
            new HttpConfiguration(),
            request
        );

        // then
        verify(request, never()).getHttpFields();
    }

    private static InetSocketAddress address(String host) {
        return new InetSocketAddress(host, 12345);
    }
}
