package io.github.wrrfsub.onetake.mcp;

import java.util.Base64;
import java.util.StringJoiner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public final class ToolResult {
	private final JsonArray content = new JsonArray();
	private final boolean error;

	private ToolResult(boolean error) {
		this.error = error;
	}

	public static ToolResult text(String text) {
		return new ToolResult(false).addText(text);
	}

	static ToolResult error(String text) {
		return new ToolResult(true).addText(text);
	}

	public ToolResult withJpeg(byte[] jpeg) {
		JsonObject image = new JsonObject();
		image.addProperty("type", "image");
		image.addProperty("data", Base64.getEncoder().encodeToString(jpeg));
		image.addProperty("mimeType", "image/jpeg");
		content.add(image);
		return this;
	}

	/** Only the text, without pictures. */
	@Override
	public String toString() {
		StringJoiner text = new StringJoiner("\n");

		for (JsonElement part : content) {
			if (part.getAsJsonObject().has("text")) {
				text.add(part.getAsJsonObject().get("text").getAsString());
			}
		}

		return text.toString();
	}

	JsonObject toJson() {
		JsonObject result = new JsonObject();
		result.add("content", content);
		result.addProperty("isError", error);
		return result;
	}

	private ToolResult addText(String text) {
		JsonObject part = new JsonObject();
		part.addProperty("type", "text");
		part.addProperty("text", text);
		content.add(part);
		return this;
	}
}
