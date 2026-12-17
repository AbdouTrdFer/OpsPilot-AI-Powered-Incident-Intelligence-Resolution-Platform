package com.opspilot.analysis.llm;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;

/**
 * Minimal local stand-in for the Anthropic Messages API used by tests. It records each request and
 * replies with a configurable status and body, so tests never call the real API or need a key.
 */
final class StubAnthropicServer implements AutoCloseable {

	record RecordedRequest(String path, Map<String, List<String>> headers, String body) {

		String header(String name) {
			return headers.entrySet().stream()
				.filter(entry -> entry.getKey().equalsIgnoreCase(name))
				.flatMap(entry -> entry.getValue().stream())
				.findFirst()
				.orElse(null);
		}

	}

	private final HttpServer server;
	private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
	private final AtomicReference<Integer> status = new AtomicReference<>(200);
	private final AtomicReference<String> body = new AtomicReference<>("{}");

	StubAnthropicServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			requests.add(new RecordedRequest(exchange.getRequestURI().getPath(), Map.copyOf(exchange.getRequestHeaders()),
				requestBody));
			byte[] response = body.get().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			exchange.sendResponseHeaders(status.get(), response.length);
			try (OutputStream output = exchange.getResponseBody()) {
				output.write(response);
			}
		});
		server.start();
	}

	String baseUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	void respond(int statusCode, String responseBody) {
		status.set(statusCode);
		body.set(responseBody);
	}

	List<RecordedRequest> requests() {
		return requests;
	}

	static String message(String stopReason, String text) {
		return """
			{"id": "msg_test", "type": "message", "role": "assistant", "model": "claude-opus-5-5",
			 "content": [{"type": "text", "text": %s}],
			 "stop_reason": "%s", "stop_sequence": null,
			 "usage": {"input_tokens": 1200, "output_tokens": 300}}
			""".formatted(jsonString(text), stopReason);
	}

	static String error(String type, String message) {
		return """
			{"type": "error", "error": {"type": "%s", "message": "%s"}}
			""".formatted(type, message);
	}

	private static String jsonString(String text) {
		return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
	}

	@Override
	public void close() {
		server.stop(0);
	}

}
