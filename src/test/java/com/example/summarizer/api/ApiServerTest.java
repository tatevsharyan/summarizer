package com.example.summarizer.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.example.summarizer.llm.ClaudeClient;
import com.example.summarizer.llm.FakeClaudeClient;

/**
 * Against a real Tomcat on 127.0.0.1: the servlet container's own upload limit, which MockMvc
 * does not apply, follows {@code summarizer.max-file-size}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "summarizer.max-file-size=1KB")
class ApiServerTest {

    @TestConfiguration
    static class FakeClaude {
        @Bean
        @Primary
        ClaudeClient fakeClaudeClient() {
            return new FakeClaudeClient();
        }
    }

    @LocalServerPort
    private int port;

    @Test
    void theContainerRefusesAnUploadOverTheLimitWithA413Problem() throws Exception {
        String boundary = "----summarizer-test";
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"big.txt\"\r\n"
                + "Content-Type: text/plain\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes("x".repeat(3_000).getBytes(StandardCharsets.UTF_8));
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/summarize/file"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(413);
            assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
            assertThat(response.body())
                    .contains("The file is over the limit of 1024 bytes (summarizer.max-file-size).");
        }
    }
}
