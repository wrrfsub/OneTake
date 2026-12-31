package io.github.wrrfsub.onetake.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.wrrfsub.onetake.Resources;
import io.github.wrrfsub.onetake.mcp.McpTool;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.Replays;
import io.github.wrrfsub.onetake.video.Library;

class ToolsTest {
	@TempDir
	private Path folder;
	private List<McpTool> tools;

	@BeforeEach
	void open() throws IOException {
		Library library = new Library(folder);
		tools = Tools.create(library, new Workspace(library.projects()), new Production(library), new Jobs(), new Replays(library.replays()));
	}

	@ParameterizedTest
	@ValueSource(classes = {SceneInfoTool.Input.class, GoToTool.Input.class, LookTool.Input.class, FilmTool.Input.class,
			MakeVideoTool.Input.class, TimelineTool.Input.class, ProgressTool.Input.class, FindSpotsTool.Input.class, ListenTool.Input.class, ActTool.Input.class,
			ReplayTool.Input.class, GuideTool.Input.class, ComposeTool.Input.class})
	void schemasDescribeTheirInput(Class<?> input) {
		Set<String> fields = Arrays.stream(input.getRecordComponents())
				.map(component -> snakeCase(component.getName()))
				.collect(Collectors.toSet());

		assertTrue(definitions().anyMatch(definition -> properties(definition).equals(fields)), () -> "No schema with " + fields);
	}

	@Test
	void everyToolSaysWhatItDoes() {
		definitions().forEach(definition -> {
			assertTrue(definition.get("description").getAsString().length() > 40);
			assertTrue(definition.has("annotations"));
		});
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '~', value = {
			"film | {'name': '../x', 'keyframes': [], 'seconds': 5} | name can only use",
			"film | {'name': 'x', 'keyframes': [], 'seconds': 5} | keyframes needs 1 to 20",
			"film | {'name': 'x', 'seconds': 500} | seconds has to be a number from 0.5 to 60",
			"timeline | {'width': 1921} | width has to be an even number",
			"timeline | {'shots': ['gate']} | no shot called gate",
			"timeline | {'music': 'missing.mp3'} | no file called missing.mp3",
			"film | {'name': 'x', 'seconds': 5, 'keyframes': [{'at': 2, 'position': [0, 1, 2], 'target': [0, 1, 9]}, {'position': [0, 1, 2], 'target': [0, 1, 9]}]} | Keyframe 2 at has to be a number",
			"film | {'name': 'x', 'seconds': 5, 'speed': 2} | Unknown argument speed",
			"film | {'name': 'x', 'seconds': 'long'} | don't match the schema",
			"film | {'name': 'x', 'seconds': 5, 'keyframes': [{'position': [0, 1, 2], 'target': [0, 1, 2]}]} | its own position",
			"film | {'name': 'x', 'seconds': 5, 'world_speed': 9, 'keyframes': [{'position': [0, 1, 2], 'target': [0, 1, 9]}]} | world_speed has to be a number from 0 to 8",
			"film | {'name': 'x', 'seconds': 5, 'cast': [{'act': 'bob'}], 'keyframes': [{'position': [0, 1, 2], 'target': [0, 1, 9]}]} | no act called bob",
			"act | {'name': 'x', 'path': []} | path needs 1 to 40",
			"act | {'name': 'x', 'path': [[0, 1, 2]], 'count': 500} | count has to be a number from 1 to 40",
			"film | {'name': 'x', 'seconds': 5, 'effects': [{'kind': 'firework', 'at': 9}], 'keyframes': [{'position': [0, 1, 2], 'target': [0, 1, 9]}]} | Effect 1 at has to be a number from 0 to 5",
			"film | {'name': 'x', 'seconds': 5, 'text_color': 'red', 'keyframes': [{'position': [0, 1, 2], 'target': [0, 1, 9]}]} | text_color has to look like",
			"compose | {'name': 'x', 'parts': [{'part': 'solo', 'bars': 4}]} | Part 1 part has to be one of",
			"compose | {'name': 'x', 'parts': [{'part': 'drop', 'bars': 32}, {'part': 'drop', 'bars': 32}, {'part': 'drop', 'bars': 32}, {'part': 'drop', 'bars': 32}]} | Use fewer bars",
			"look | {'views': [{'position': [0, 1], 'target': [0, 1, 2]}]} | View 1 position has to be [x, y, z]",
			"make_video | {'name': 'x'} | no shots on the timeline",
			"listen | {'music': 'missing.mp3'} | no file called missing.mp3",
			"progress | {} | Nothing was started yet",
	})
	void explainsWrongInput(String tool, String arguments, String expected) {
		JsonObject json = JsonParser.parseString(arguments).getAsJsonObject();
		ToolException problem = assertThrows(ToolException.class, () -> tool(tool).call(json));

		assertTrue(problem.getMessage().contains(expected), problem.getMessage());
	}

	@Test
	void everyToolHasANameInTheChat() {
		JsonObject texts = JsonParser.parseString(Resources.read("lang/en_us.json")).getAsJsonObject();
		tools.forEach(tool -> assertTrue(texts.has("onetake.tool." + tool.name()), tool.name()));
	}

	/** Claude Code shows its AI only the first 2048 characters of these. */
	@Test
	void nothingIsCutOff() {
		assertTrue(Resources.read("instructions.md").length() < 2048);
		definitions().forEach(definition -> assertTrue(definition.get("description").getAsString().length() < 2048));
	}

	@Test
	void namesAreUnique() {
		assertEquals(13, definitions().map(definition -> definition.get("name")).distinct().count());
	}

	private McpTool tool(String name) {
		return tools.stream().filter(tool -> tool.name().equals(name)).findFirst().orElseThrow();
	}

	private Stream<JsonObject> definitions() {
		return tools.stream().map(McpTool::definition);
	}

	private static Set<String> properties(JsonObject definition) {
		return definition.getAsJsonObject("inputSchema").getAsJsonObject("properties").keySet();
	}

	private static String snakeCase(String name) {
		return name.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
	}
}
