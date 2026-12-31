package io.github.wrrfsub.onetake.tool;

import java.util.Set;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import io.github.wrrfsub.onetake.Resources;
import io.github.wrrfsub.onetake.mcp.McpTool;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.studio.ShootException;

/** A tool that is described by a JSON file and takes its arguments as a record. */
abstract class RecordTool<A extends Record> implements McpTool {
	private static final Gson GSON = new GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create();

	private final JsonObject definition;
	private final Class<A> argumentType;

	RecordTool(String name, Class<A> argumentType) {
		this.definition = JsonParser.parseString(Resources.read("tools/" + name + ".json")).getAsJsonObject();
		this.argumentType = argumentType;
	}

	abstract ToolResult call(A arguments) throws Exception;

	@Override
	public final JsonObject definition() {
		return definition;
	}

	@Override
	public final ToolResult call(JsonObject arguments) throws Exception {
		Set<String> known = definition.getAsJsonObject("inputSchema").getAsJsonObject("properties").keySet();

		for (String name : arguments.keySet()) {
			if (!known.contains(name)) {
				throw new ToolException("Unknown argument " + name + ". Use only: " + String.join(", ", known));
			}
		}

		try {
			return call(parse(arguments));
		} catch (ShootException e) {
			throw new ToolException(e.getMessage());
		}
	}

	private A parse(JsonObject arguments) {
		try {
			return GSON.fromJson(arguments, argumentType);
		} catch (JsonParseException | NumberFormatException e) {
			throw new ToolException("The arguments don't match the schema of the tool: " + e.getMessage());
		}
	}
}
