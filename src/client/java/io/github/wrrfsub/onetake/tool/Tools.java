package io.github.wrrfsub.onetake.tool;

import java.util.List;

import io.github.wrrfsub.onetake.mcp.McpTool;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.Replays;
import io.github.wrrfsub.onetake.video.Library;

public final class Tools {
	private Tools() {
	}

	public static List<McpTool> create(Library library, Workspace workspace, Production production, Jobs jobs, Replays replays) {
		return List.of(
				new GuideTool(),
				new SceneInfoTool(library, replays),
				new FindSpotsTool(jobs),
				new GoToTool(jobs),
				new ReplayTool(replays, jobs),
				new LookTool(jobs),
				new ActTool(library),
				new FilmTool(library, workspace, production, jobs),
				new TimelineTool(library, workspace, production),
				new ComposeTool(library, workspace, jobs),
				new ListenTool(library),
				new MakeVideoTool(workspace, production, jobs),
				new ProgressTool(jobs));
	}
}
