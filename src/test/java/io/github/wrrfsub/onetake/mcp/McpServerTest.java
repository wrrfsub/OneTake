package io.github.wrrfsub.onetake.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class McpServerTest {
	private static final String TOKEN = "secret";

	private final HttpClient client = HttpClient.newHttpClient();
	private McpServer server;

	@BeforeEach
	void start() throws IOException {
		server = new McpServer(0, TOKEN, List.of(new EchoTool()), "1.2.3", "Be nice.");
	}

	@AfterEach
	void stop() {
		client.close();
		server.close();
	}

	@ParameterizedTest
	@ValueSource(strings = {"2025-11-25", "2025-06-18", "2025-03-26"})
	void agreesOnTheVersionOfTheClient(String version) throws Exception {
		JsonObject result = result(send("initialize", "{\"protocolVersion\": \"" + version + "\"}"));

		assertEquals(version, result.get("protocolVersion").getAsString());
		assertEquals("Be nice.", result.get("instructions").getAsString());
		assertEquals("1.2.3", result.getAsJsonObject("serverInfo").get("version").getAsString());
	}

	@Test
	void offersItsNewestHandshakeToUnknownClients() throws Exception {
		assertEquals("2025-11-25", result(send("initialize", "{\"protocolVersion\": \"2031-01-01\"}")).get("protocolVersion").getAsString());
	}

	@Test
	void listsAndCallsTools() throws Exception {
		assertEquals("echo", result(send("tools/list", "{}")).getAsJsonArray("tools").get(0).getAsJsonObject().get("name").getAsString());

		JsonObject result = result(send("tools/call", "{\"name\": \"echo\", \"arguments\": {\"text\": \"hi\"}}"));
		assertFalse(result.get("isError").getAsBoolean());
		assertEquals("hi", text(result));
	}

	@Test
	void explainsWhatTheAiDidWrong() throws Exception {
		JsonObject result = result(send("tools/call", "{\"name\": \"echo\", \"arguments\": {}}"));

		assertTrue(result.get("isError").getAsBoolean());
		assertEquals("Say something.", text(result));
	}

	@Test
	void answersUnknownMethodsAndToolsWithErrors() throws Exception {
		assertEquals(-32601, errorCode(send("prompts/list", "{}")));
		assertEquals(-32602, errorCode(send("tools/call", "{\"name\": \"missing\"}")));
	}

	@Test
	void speaksTheStatelessProtocol() throws Exception {
		HttpResponse<String> response = client.send(stateless("tools/call", "echo", "2026-07-28", "2026-07-28"), HttpResponse.BodyHandlers.ofString());

		assertEquals(200, response.statusCode());
		assertEquals("complete", result(response).get("resultType").getAsString());
		assertEquals("hi", text(result(response)));
	}

	@Test
	void refusesStatelessRequestsWithWrongHeaders() throws Exception {
		HttpResponse<String> mismatch = client.send(stateless("tools/list", "echo", "2026-07-28", "2026-07-28"), HttpResponse.BodyHandlers.ofString());
		HttpResponse<String> unknown = client.send(stateless("tools/call", "echo", "2031-01-01", "2031-01-01"), HttpResponse.BodyHandlers.ofString());

		assertEquals(400, mismatch.statusCode());
		assertEquals(-32020, errorCode(mismatch));
		assertEquals(400, unknown.statusCode());
		assertEquals(-32022, errorCode(unknown));
	}

	@Test
	void acceptsNotificationsWithoutAnswer() throws Exception {
		HttpResponse<String> response = send(request().POST(body("{\"jsonrpc\": \"2.0\", \"method\": \"notifications/initialized\"}")));

		assertEquals(202, response.statusCode());
		assertEquals("", response.body());
	}

	@Test
	void keepsStrangersOut() throws Exception {
		HttpRequest.BodyPublisher ping = body("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"ping\"}");

		assertEquals(401, send(HttpRequest.newBuilder(URI.create(server.url())).POST(ping)).statusCode());
		assertEquals(401, send(HttpRequest.newBuilder(URI.create(server.url())).header("Authorization", "Bearer wrong").POST(ping)).statusCode());
		assertEquals(403, send(request().header("Origin", "https://example.com").POST(ping)).statusCode());
		assertEquals(403, send(request().header("Origin", "http://localhost.example.com").POST(ping)).statusCode());
		assertEquals(200, send(request().header("Origin", "http://localhost:3000").POST(ping)).statusCode());
	}

	@Test
	void refusesBrokenRequests() throws Exception {
		assertEquals(405, send(request().GET()).statusCode());
		assertEquals(400, send(request().POST(body("not json"))).statusCode());
		assertEquals(400, send(request().POST(body("[]"))).statusCode());
		assertEquals(413, send(request().POST(body(" ".repeat((1 << 20) + 1)))).statusCode());
	}

	private HttpResponse<String> send(String method, String params) throws Exception {
		return send(request().POST(body("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"" + method + "\", \"params\": " + params + "}")));
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	private HttpRequest.Builder request() {
		return HttpRequest.newBuilder(URI.create(server.url())).header("Authorization", "Bearer " + TOKEN);
	}

	private HttpRequest stateless(String methodHeader, String nameHeader, String versionHeader, String version) {
		return request()
				.header("MCP-Protocol-Version", versionHeader)
				.header("Mcp-Method", methodHeader)
				.header("Mcp-Name", nameHeader)
				.POST(body("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"tools/call\", \"params\": {\"name\": \"echo\", "
						+ "\"arguments\": {\"text\": \"hi\"}, \"_meta\": {\"io.modelcontextprotocol/protocolVersion\": \"" + version + "\"}}}"))
				.build();
	}

	private static HttpRequest.BodyPublisher body(String json) {
		return HttpRequest.BodyPublishers.ofString(json);
	}

	private static JsonObject result(HttpResponse<String> response) {
		return JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("result");
	}

	private static int errorCode(HttpResponse<String> response) {
		return JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonObject("error").get("code").getAsInt();
	}

	private static String text(JsonObject result) {
		return result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString();
	}

	private static final class EchoTool implements McpTool {
		@Override
		public JsonObject definition() {
			return JsonParser.parseString("{\"name\": \"echo\", \"inputSchema\": {\"type\": \"object\"}}").getAsJsonObject();
		}

		@Override
		public ToolResult call(JsonObject arguments) {
			if (!arguments.has("text")) {
				throw new ToolException("Say something.");
			}

			return ToolResult.text(arguments.get("text").getAsString());
		}
	}
}
