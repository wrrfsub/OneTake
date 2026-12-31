package io.github.wrrfsub.onetake.mcp;

import com.google.gson.JsonObject;

public interface McpTool {
	/** The tool as listed to the client: name, description, inputSchema and annotations. */
	JsonObject definition();

	/** @throws ToolException if the AI can fix the problem by calling the tool in another way */
	ToolResult call(JsonObject arguments) throws Exception;

	default String name() {
		return definition().get("name").getAsString();
	}
}
