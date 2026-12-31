package io.github.wrrfsub.onetake.mcp;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Answers MCP messages without knowing how they are transported. Speaks the stateless protocol from 2026 and the older
 * ones that start with a handshake.
 */
final class McpProtocol {
	static final String STATELESS_VERSION = "2026-07-28";
	static final List<String> HANDSHAKE_VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26");

	private static final Logger LOGGER = LoggerFactory.getLogger("onetake/mcp");
	private static final String META = "io.modelcontextprotocol/";
	private static final long CACHE_MILLIS = 3_600_000;

	private static final int INVALID_REQUEST = -32600;
	private static final int METHOD_NOT_FOUND = -32601;
	private static final int INVALID_PARAMS = -32602;
	private static final int HEADER_MISMATCH = -32020;
	private static final int UNSUPPORTED_VERSION = -32022;

	record Request(JsonElement body, Function<String, String> headers) {
	}

	/** @param body null if there is nothing to answer */
	record Response(int status, JsonObject body) {
	}

	private static final class ProtocolException extends Exception {
		private final int status;
		private final int code;
		private final JsonObject data;

		private ProtocolException(int status, int code, String message, JsonObject data) {
			super(message);
			this.status = status;
			this.code = code;
			this.data = data;
		}
	}

	private final Map<String, McpTool> tools = new LinkedHashMap<>();
	private final String version;
	private final String instructions;

	McpProtocol(List<McpTool> tools, String version, String instructions) {
		tools.forEach(tool -> this.tools.put(tool.name(), tool));
		this.version = version;
		this.instructions = instructions;
	}

	/** @return how the AI app calls itself, or null if the message doesn't say it */
	static String clientName(JsonElement body) {
		if (!(body instanceof JsonObject message)) {
			return null;
		}

		JsonObject params = object(message, "params");
		JsonObject client = params.has("clientInfo") ? object(params, "clientInfo") : object(object(params, "_meta"), META + "clientInfo");
		JsonElement name = client.has("title") ? client.get("title") : client.get("name");
		return isString(name) ? name.getAsString() : null;
	}

	Response handle(Request request) {
		if (!(request.body() instanceof JsonObject message) || !isString(message.get("method"))) {
			return new Response(400, error(JsonNull.INSTANCE, INVALID_REQUEST, "Expected a single JSON-RPC message", null));
		}

		JsonElement id = message.get("id");

		if (id == null) {
			return new Response(202, null);
		}

		try {
			return new Response(200, success(id, answer(message, request.headers())));
		} catch (ProtocolException e) {
			return new Response(e.status, error(id, e.code, e.getMessage(), e.data));
		}
	}

	private JsonObject answer(JsonObject message, Function<String, String> headers) throws ProtocolException {
		String method = message.get("method").getAsString();
		JsonObject params = object(message, "params");
		String requested = statelessVersion(params);

		if (requested != null) {
			validateStateless(requested, method, params, headers);
		}

		JsonObject result = switch (method) {
			case "initialize" -> initialize(params);
			case "ping" -> new JsonObject();
			case "server/discover" -> discover();
			case "tools/list" -> listTools();
			case "tools/call" -> callTool(params);
			default -> throw new ProtocolException(requested == null ? 200 : 404, METHOD_NOT_FOUND, "Unknown method: " + method, null);
		};

		if (requested != null) {
			result.addProperty("resultType", "complete");
		}

		return result;
	}

	private static String statelessVersion(JsonObject params) {
		JsonElement requested = object(params, "_meta").get(META + "protocolVersion");
		return isString(requested) ? requested.getAsString() : null;
	}

	private static void validateStateless(String requested, String method, JsonObject params, Function<String, String> headers)
			throws ProtocolException {
		requireHeader(headers, "MCP-Protocol-Version", requested);
		requireHeader(headers, "Mcp-Method", method);

		if (method.equals("tools/call") && isString(params.get("name"))) {
			requireHeader(headers, "Mcp-Name", params.get("name").getAsString());
		}

		if (!requested.equals(STATELESS_VERSION)) {
			JsonObject data = new JsonObject();
			data.add("supported", supportedVersions());
			data.addProperty("requested", requested);
			throw new ProtocolException(400, UNSUPPORTED_VERSION, "Unsupported protocol version", data);
		}
	}

	private static void requireHeader(Function<String, String> headers, String name, String expected) throws ProtocolException {
		String actual = headers.apply(name);

		if (actual == null || !decodeHeader(actual).equals(expected)) {
			throw new ProtocolException(400, HEADER_MISMATCH, "Header mismatch: " + name + " has to be '" + expected + "'", null);
		}
	}

	private static String decodeHeader(String value) {
		String prefix = "=?base64?";
		String suffix = "?=";

		if (!value.startsWith(prefix) || !value.endsWith(suffix) || value.length() < prefix.length() + suffix.length()) {
			return value;
		}

		try {
			String encoded = value.substring(prefix.length(), value.length() - suffix.length());
			return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
		} catch (IllegalArgumentException e) {
			return value;
		}
	}

	private JsonObject initialize(JsonObject params) {
		JsonElement requested = params.get("protocolVersion");
		boolean supported = isString(requested) && HANDSHAKE_VERSIONS.contains(requested.getAsString());

		JsonObject result = new JsonObject();
		result.addProperty("protocolVersion", supported ? requested.getAsString() : HANDSHAKE_VERSIONS.getFirst());
		result.add("capabilities", capabilities());
		result.add("serverInfo", serverInfo());
		result.addProperty("instructions", instructions);
		return result;
	}

	private JsonObject discover() {
		JsonObject meta = new JsonObject();
		meta.add(META + "serverInfo", serverInfo());

		JsonObject result = cacheable();
		result.add("supportedVersions", supportedVersions());
		result.add("capabilities", capabilities());
		result.add("_meta", meta);
		result.addProperty("instructions", instructions);
		return result;
	}

	private JsonObject listTools() {
		JsonArray list = new JsonArray();
		tools.values().forEach(tool -> list.add(tool.definition()));

		JsonObject result = cacheable();
		result.add("tools", list);
		return result;
	}

	private JsonObject callTool(JsonObject params) throws ProtocolException {
		JsonElement name = params.get("name");
		McpTool tool = isString(name) ? tools.get(name.getAsString()) : null;

		if (tool == null) {
			throw new ProtocolException(200, INVALID_PARAMS, "Unknown tool: " + name, null);
		}

		try {
			return tool.call(object(params, "arguments")).toJson();
		} catch (ToolException e) {
			return ToolResult.error(e.getMessage()).toJson();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return ToolResult.error("Minecraft is closing.").toJson();
		} catch (Exception e) {
			LOGGER.error("Tool {} failed", tool.name(), e);
			return ToolResult.error("Something went wrong in OneTake: " + e + ". The game log has the details.").toJson();
		}
	}

	private JsonObject serverInfo() {
		JsonObject info = new JsonObject();
		info.addProperty("name", "onetake");
		info.addProperty("title", "OneTake");
		info.addProperty("version", version);
		return info;
	}

	private static JsonObject capabilities() {
		JsonObject capabilities = new JsonObject();
		capabilities.add("tools", new JsonObject());
		return capabilities;
	}

	private static JsonObject cacheable() {
		JsonObject result = new JsonObject();
		result.addProperty("ttlMs", CACHE_MILLIS);
		result.addProperty("cacheScope", "private");
		return result;
	}

	private static JsonArray supportedVersions() {
		JsonArray versions = new JsonArray();
		versions.add(STATELESS_VERSION);
		HANDSHAKE_VERSIONS.forEach(versions::add);
		return versions;
	}

	private static JsonObject success(JsonElement id, JsonObject result) {
		JsonObject message = envelope(id);
		message.add("result", result);
		return message;
	}

	private static JsonObject error(JsonElement id, int code, String text, JsonObject data) {
		JsonObject error = new JsonObject();
		error.addProperty("code", code);
		error.addProperty("message", text);

		if (data != null) {
			error.add("data", data);
		}

		JsonObject message = envelope(id);
		message.add("error", error);
		return message;
	}

	private static JsonObject envelope(JsonElement id) {
		JsonObject message = new JsonObject();
		message.addProperty("jsonrpc", "2.0");
		message.add("id", id);
		return message;
	}

	private static JsonObject object(JsonObject parent, String name) {
		return parent.get(name) instanceof JsonObject object ? object : new JsonObject();
	}

	private static boolean isString(JsonElement element) {
		return element instanceof JsonPrimitive primitive && primitive.isString();
	}
}
