package io.github.wrrfsub.onetake.tool;

import java.util.List;

import io.github.wrrfsub.onetake.mcp.McpTool;
import io.github.wrrfsub.onetake.video.Library;

public final class Tools {
	private Tools() {
	}

	public static List<McpTool> create(Library library) {
		Jobs jobs = new Jobs();
		return List.of(
				new SceneInfoTool(library),
				new FindSpotsTool(jobs),
				new GoToTool(jobs),
				new LookTool(jobs),
				new FilmTool(library, jobs),
				new ListenTool(library),
				new MakeVideoTool(library, jobs),
				new ProgressTool(jobs));
	}
}
