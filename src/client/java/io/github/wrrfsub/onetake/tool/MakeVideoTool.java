package io.github.wrrfsub.onetake.tool;

import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Workspace;

final class MakeVideoTool extends RecordTool<MakeVideoTool.Input> {
	record Input(String name) {
	}

	private final Workspace workspace;
	private final Production production;
	private final Jobs jobs;

	MakeVideoTool(Workspace workspace, Production production, Jobs jobs) {
		super("make_video", Input.class);
		this.workspace = workspace;
		this.production = production;
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		production.start(jobs, workspace.project(), input.name());
		return jobs.await();
	}
}
