package com.xiaofengzhuxue.ai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class AiModelsTimeoutTest {
    @Test
    void indexTimeoutCanBeConfiguredWithoutChangingOnlineQueryTimeout() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/embeddings", exchange -> {
            try {
                Thread.sleep(1500);
                var body = """
                        {"object":"list","model":"mock","data":[{"object":"embedding","index":0,"embedding":[1.0,2.0]}],"usage":{"prompt_tokens":1,"total_tokens":1}}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            String localUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            var models = new AiModels("https://example.invalid", "", "remote", localUrl,
                    "local", false, "mock", 2, 1);
            assertThrows(RuntimeException.class, () -> models.indexEmbeddings.embed("test"));
            assertEquals(2, models.embeddings.embed("test").length);
        } finally {
            server.stop(0);
        }
    }
}
