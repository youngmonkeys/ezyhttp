package com.tvd12.ezyhttp.server.core.test.request;

import com.tvd12.ezyhttp.core.constant.ContentTypes;
import com.tvd12.ezyhttp.server.core.request.BufferedBodyHttpServletRequest;

import javax.servlet.http.HttpServletRequest;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.function.IntFunction;

public class FormParameterDecodeBenchmark {

    private static final int MAX_PARAMETER_COUNT = 1000;
    private static final int ATTACK_BODY_SIZE = 2 * 1024 * 1024 - 16;

    public static void main(String[] args) {
        run("normal form, 20 parameters", 100_000, normalBody(20));
        run("normal form, 1000 parameters", 2_000, normalBody(1000));
        run("2MB distinct names", 20, attackBody(i -> Integer.toString(i, 36) + "&"));
        run("2MB same name", 20, attackBody(i -> "a&"));
        run("2MB same name with value", 20, attackBody(i -> "a=1&"));
    }

    private static byte[] normalBody(int parameterCount) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < parameterCount; ++i) {
            builder.append("field").append(i).append("=value+").append(i).append('&');
        }
        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] attackBody(IntFunction<String> parameterSupplier) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; builder.length() < ATTACK_BODY_SIZE; ++i) {
            builder.append(parameterSupplier.apply(i));
        }
        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void run(String name, int iterations, byte[] body) {
        HttpServletRequest request = newFormRequest();
        measure(request, body, iterations);
        boolean accepted = decode(request, body);
        long allocatedBefore = allocatedBytes();
        long start = System.nanoTime();
        measure(request, body, iterations);
        long elapsed = System.nanoTime() - start;
        long allocated = allocatedBytes() - allocatedBefore;
        System.out.printf(
            "%-30s %-8s time: %10.3f ms/op  alloc: %10.1f KB/op%n",
            name,
            accepted ? "accepted" : "rejected",
            elapsed / 1e6 / iterations,
            allocated / 1024.0 / iterations
        );
    }

    private static void measure(
        HttpServletRequest request,
        byte[] body,
        int iterations
    ) {
        for (int i = 0; i < iterations; ++i) {
            decode(request, body);
        }
    }

    private static boolean decode(HttpServletRequest request, byte[] body) {
        try {
            return new BufferedBodyHttpServletRequest(
                request,
                body,
                MAX_PARAMETER_COUNT
            ).getParameterNames().hasMoreElements();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private static HttpServletRequest newFormRequest() {
        return (HttpServletRequest) Proxy.newProxyInstance(
            FormParameterDecodeBenchmark.class.getClassLoader(),
            new Class<?>[] {HttpServletRequest.class},
            (proxy, method, args) ->
                method.getName().equals("getContentType")
                    ? ContentTypes.APPLICATION_X_WWW_FORM_URLENCODED
                    : null
        );
    }

    private static long allocatedBytes() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
            .getThreadAllocatedBytes(Thread.currentThread().getId());
    }
}
