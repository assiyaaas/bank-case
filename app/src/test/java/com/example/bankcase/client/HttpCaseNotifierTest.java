package com.example.bankcase.client;

import com.example.bankcase.domain.CaseId;
import com.example.bankcase.domain.CaseStatus;
import com.example.bankcase.domain.DownstreamRejected;
import com.example.bankcase.domain.DownstreamUnavailable;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HttpCaseNotifierTest {

    @Test
    void slowDownstreamIsUnavailableAfter200ms() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/notifications", ex -> {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
        try {
            var notifier = notifier(server, Duration.ofMillis(200));
            assertThrows(DownstreamUnavailable.class,
                    () -> notifier.caseMoved(CaseId.newId(), new CaseStatus.Resolved()));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fast503IsUnavailableAndPostedOnce() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = answering(503, calls, new AtomicReference<>());
        try {
            var notifier = notifier(server, Duration.ofSeconds(2));
            assertThrows(DownstreamUnavailable.class,
                    () -> notifier.caseMoved(CaseId.newId(), new CaseStatus.Resolved()));
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fast429IsUnavailableAndPostedOnce() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = answering(429, calls, new AtomicReference<>());
        try {
            var notifier = notifier(server, Duration.ofSeconds(2));
            assertThrows(DownstreamUnavailable.class,
                    () -> notifier.caseMoved(CaseId.newId(), new CaseStatus.Resolved()));
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fast400IsRejectedAndPostedOnce() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = answering(400, calls, new AtomicReference<>());
        try {
            var notifier = notifier(server, Duration.ofSeconds(2));
            assertThrows(DownstreamRejected.class,
                    () -> notifier.caseMoved(CaseId.newId(), new CaseStatus.Resolved()));
            assertEquals(1, calls.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void outgoingPostCarriesTheCorrelationId() throws IOException {
        AtomicReference<String> seen = new AtomicReference<>();
        HttpServer server = answering(204, new AtomicInteger(), seen);
        MDC.put("correlationId", "bank-4421");
        try {
            notifier(server, Duration.ofSeconds(2)).caseMoved(CaseId.newId(), new CaseStatus.Resolved());
            assertEquals("bank-4421", seen.get());
        } finally {
            MDC.clear();
            server.stop(0);
        }
    }

    private static HttpServer answering(int status, AtomicInteger calls, AtomicReference<String> header)
            throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/notifications", ex -> {
            calls.incrementAndGet();
            header.set(ex.getRequestHeaders().getFirst("X-Correlation-Id"));
            ex.getRequestBody().readAllBytes();
            ex.sendResponseHeaders(status, -1);
            ex.close();
        });
        server.start();
        return server;
    }

    private static HttpCaseNotifier notifier(HttpServer server, Duration timeout) {
        var props = new DownstreamProperties(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), timeout);
        return new HttpCaseNotifier(DownstreamConfig.downstream(RestClient.builder(), props));
    }
}
