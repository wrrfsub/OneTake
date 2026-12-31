package io.github.wrrfsub.onetake.tool;

import io.github.wrrfsub.onetake.Resources;
import io.github.wrrfsub.onetake.mcp.ToolResult;

/** Teaches how to film. AI apps cut long instructions of servers off, but not the answers of tools. */
final class GuideTool extends RecordTool<GuideTool.Input> {
	record Input() {
	}

	GuideTool() {
		super("guide", Input.class);
	}

	@Override
	ToolResult call(Input input) {
		return ToolResult.text(Resources.read("guide.md"));
	}
}
