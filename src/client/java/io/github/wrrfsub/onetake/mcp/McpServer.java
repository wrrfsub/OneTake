package io.github.wrrfsub.onetake.mcp;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Serves MCP over HTTP, only to programs on this computer that know the token. */
public final class McpServer implements AutoCloseable {
	/** At the end of the address for the AI in the editor, to tell it from the ones outside of the game. */
	public static final String CHAT = "chat";
	private static final String PATH = "/mcp";
	private static final int GUEST_NAME_LENGTH = 40;
	private static final int MAX_BODY_BYTES = 1 << 20;
	private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

	/**
	 * An AI app outside of the game.
	 *
	 * @param millis when it last sent something
	 */
	public record Guest(String name, long millis) {
	}

	private final HttpServer http;
	private final ExecutorService executor;
	private final McpProtocol protocol;
	private final byte[] authorization;
	private volatile Guest guest;

	/** @param port 0 to use any free port */
	public McpServer(int port, String token, List<McpTool> tools, String version, String instructions) throws IOException {
		this.protocol = new McpProtocol(tools, version, instructions);
		this.authorization = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
		this.executor = Executors.newThreadPerTaskExecutor(Thread.ofPlatform().daemon().name("OneTake MCP ", 0).factory());
		this.http = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
		this.http.setExecutor(executor);
		this.http.createContext(PATH, this::handle);
		this.http.start();
	}

	public String url() {
		return "http://127.0.0.1:" + http.getAddress().getPort() + PATH;
	}

	public Optional<Guest> guest() {
		return Optional.ofNullable(guest);
	}

	@Override
	public void close() {
		http.stop(0);
		executor.shutdownNow();
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			if (!isLocalOrigin(exchange.getRequestHeaders().getFirst("Origin"))) {
				exchange.sendResponseHeaders(403, -1);
			} else if (!isAuthorized(exchange.getRequestHeaders().getFirst("Authorization"))) {
				exchange.sendResponseHeaders(401, -1);
			} else if (!exchange.getRequestMethod().equals("POST")) {
				exchange.getResponseHeaders().set("Allow", "POST");
				exchange.sendResponseHeaders(405, -1);
			} else {
				answer(exchange);
			}
		}
	}

	private void answer(HttpExchange exchange) throws IOException {
		byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);

		if (body.length > MAX_BODY_BYTES) {
			exchange.sendResponseHeaders(413, -1);
			return;
		}

		var request = new McpProtocol.Request(parse(body), exchange.getRequestHeaders()::getFirst);

		if (!CHAT.equals(exchange.getRequestURI().getQuery())) {
			String name = McpProtocol.clientName(request.body());
			guest = new Guest(name != null ? name.substring(0, Math.min(GUEST_NAME_LENGTH, name.length()))
					: guest != null ? guest.name() : "AI app", System.currentTimeMillis());
		}

		McpProtocol.Response response = protocol.handle(request);

		if (response.body() == null) {
			exchange.sendResponseHeaders(response.status(), -1);
			return;
		}

		byte[] json = response.body().toString().getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(response.status(), json.length);
		exchange.getResponseBody().write(json);
	}

	private boolean isAuthorized(String header) {
		return header != null && MessageDigest.isEqual(authorization, header.getBytes(StandardCharsets.UTF_8));
	}

	private static boolean isLocalOrigin(String origin) {
		if (origin == null) {
			return true;
		}

		try {
			String host = URI.create(origin).getHost();
			return host != null && LOCAL_HOSTS.contains(host);
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	private static JsonElement parse(byte[] body) {
		try {
			return JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
		} catch (JsonParseException e) {
			return JsonNull.INSTANCE;
		}
	}
}
