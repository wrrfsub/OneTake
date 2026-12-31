package io.github.wrrfsub.onetake.tool;

import io.github.wrrfsub.onetake.mcp.ToolResult;

final class ProgressTool extends RecordTool<ProgressTool.Input> {
	record Input() {
	}

	private final Jobs jobs;

	ProgressTool(Jobs jobs) {
		super("progress", Input.class);
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		return jobs.await();
	}
}
