package com.tvd12.ezyhttp.server.tomcat.test;

import com.tvd12.ezyhttp.server.core.ApplicationContext;
import com.tvd12.ezyhttp.server.core.ApplicationContextBuilder;
import com.tvd12.ezyhttp.server.core.EzyHttpApplication;
import com.tvd12.ezyhttp.server.core.annotation.ApplicationBootstrap;
import com.tvd12.ezyhttp.server.tomcat.TomcatApplicationBootstrap;
import com.tvd12.test.assertion.Asserts;
import org.testng.annotations.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.stream.Collectors;

public class TomcatApplicationStopTest {

    private static final long STOP_TIMEOUT = 10000;

    @Test
    public void stopApplicationCompletelyTest() throws Exception {
        // given
        Set<Thread> threadsBefore = getNonDaemonThreads();
        int port = findFreePort();
        int managementPort = findFreePort();
        ApplicationContext context = new ApplicationContextBuilder()
            .scan(getClass().getPackage().getName())
            .build();
        TomcatApplicationBootstrap bootstrap = context
            .getAnnotatedSingleton(ApplicationBootstrap.class);
        bootstrap.setHost("127.0.0.1");
        bootstrap.setPort(port);
        bootstrap.setManagementEnable(true);
        bootstrap.setManagementHost("127.0.0.1");
        bootstrap.setManagementPort(managementPort);
        EzyHttpApplication sut = new EzyHttpApplication(context);

        try {
            sut.start();
            Asserts.assertTrue(isListening(port));
            Asserts.assertTrue(isListening(managementPort));
        } finally {
            // when
            sut.stop();
        }

        // then
        Asserts.assertFalse(isListening(port));
        Asserts.assertFalse(isListening(managementPort));
        Asserts.assertEquals(
            waitForNewThreadsToStop(threadsBefore).toString(),
            "[]"
        );
    }

    private static Set<Thread> waitForNewThreadsToStop(
        Set<Thread> threadsBefore
    ) throws InterruptedException {
        long deadline = System.currentTimeMillis() + STOP_TIMEOUT;
        while (true) {
            Set<Thread> threads = getNonDaemonThreads();
            threads.removeAll(threadsBefore);
            if (threads.isEmpty() || System.currentTimeMillis() > deadline) {
                return threads;
            }
            Thread.sleep(50);
        }
    }

    private static Set<Thread> getNonDaemonThreads() {
        return Thread.getAllStackTraces()
            .keySet()
            .stream()
            .filter(it -> it.isAlive() && !it.isDaemon())
            .collect(Collectors.toSet());
    }

    private static boolean isListening(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 1000);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
