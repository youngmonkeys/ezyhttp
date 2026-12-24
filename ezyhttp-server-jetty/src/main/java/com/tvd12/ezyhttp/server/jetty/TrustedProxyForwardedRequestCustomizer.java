package com.tvd12.ezyhttp.server.jetty;

import org.eclipse.jetty.server.Connector;
import org.eclipse.jetty.server.ForwardedRequestCustomizer;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.Request;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.regex.Pattern;

import static com.tvd12.ezyfox.io.EzyStrings.isBlank;

public class TrustedProxyForwardedRequestCustomizer
    extends ForwardedRequestCustomizer {

    private final Pattern trustedProxiesPattern;

    public TrustedProxyForwardedRequestCustomizer() {
        this(null);
    }

    public TrustedProxyForwardedRequestCustomizer(String trustedProxiesRegex) {
        this.trustedProxiesPattern = isBlank(trustedProxiesRegex)
            ? null
            : Pattern.compile(trustedProxiesRegex.trim());
    }

    @Override
    public void customize(
        Connector connector,
        HttpConfiguration config,
        Request request
    ) {
        if (isTrustedProxy(request.getRemoteInetSocketAddress())) {
            super.customize(connector, config, request);
        }
    }

    public boolean isTrustedProxy(InetSocketAddress remoteAddress) {
        if (remoteAddress == null) {
            return false;
        }
        InetAddress address = remoteAddress.getAddress();
        if (address == null) {
            return false;
        }
        if (trustedProxiesPattern != null) {
            return trustedProxiesPattern
                .matcher(address.getHostAddress())
                .matches();
        }
        return address.isLoopbackAddress()
            || address.isSiteLocalAddress()
            || address.isLinkLocalAddress()
            || isUniqueLocalIpv6Address(address);
    }

    private static boolean isUniqueLocalIpv6Address(InetAddress address) {
        return address instanceof Inet6Address
            && (address.getAddress()[0] & 0xfe) == 0xfc;
    }
}
