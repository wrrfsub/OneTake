package io.github.wrrfsub.onetake.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AssistantTest {
	@TempDir
	Path folder;

	@Test
	void namesModelsLikePeopleDo() {
		assertEquals("Opus 5.6", ClaudeCode.readable("claude-opus-5-6"));
		assertEquals("Haiku 4.5", ClaudeCode.readable("claude-haiku-4-5-20251001"));
		assertEquals("something-else", ClaudeCode.readable("something-else"));
	}

	@Test
	void showsWhatClaudeWritesAndDoes() {
		ClaudeCode claude = new ClaudeCode(folder, "", null);
		claude.receive(json("{'type': 'system', 'model': 'claude-sonnet-5-6'}"));
		claude.receive(json("{'type': 'stream_event', 'event': {'type': 'content_block_start', 'content_block': {'type': 'text'}}}"));
		claude.receive(json("{'type': 'stream_event', 'event': {'type': 'content_block_delta', 'delta': {'text': 'Filming'}}}"));
		claude.receive(json("{'type': 'stream_event', 'event': {'type': 'content_block_delta', 'delta': {'text': ' now.'}}}"));
		claude.receive(json("{'type': 'assistant', 'message': {'content': [{'type': 'tool_use', 'name': 'mcp__onetake__film', 'input': {'name': 'intro'}}]}}"));

		assertEquals("Sonnet 5.6", claude.modelName());
		assertEquals(List.of(
				new Conversation.Message(Conversation.Speaker.AI, "Filming now.", ""),
				new Conversation.Message(Conversation.Speaker.TOOL, "film", "intro")), claude.conversation().messages());
	}

	@Test
	void showsEveryToolOfAnAgentOnce() throws Exception {
		AcpAgent agent = new AcpAgent("a", "Agent", "agent", List.of(), Map.of(), folder, "", null);
		agent.receive(update("{'sessionUpdate': 'agent_message_chunk', 'content': {'type': 'text', 'text': 'Hello'}}"));
		agent.receive(update("{'sessionUpdate': 'tool_call', 'toolCallId': '1', 'title': 'onetake_film', 'status': 'pending'}"));
		agent.receive(update("{'sessionUpdate': 'tool_call_update', 'toolCallId': '1', 'title': 'onetake_film', 'status': 'in_progress', 'rawInput': {'name': 'intro'}}"));
		agent.receive(update("{'sessionUpdate': 'tool_call_update', 'toolCallId': '1', 'title': 'onetake_film', 'status': 'completed'}"));

		assertEquals(List.of(
				new Conversation.Message(Conversation.Speaker.AI, "Hello", ""),
				new Conversation.Message(Conversation.Speaker.TOOL, "film", "intro")), agent.conversation().messages());
	}

	@Test
	void onlyAllowsAgentsToUseTheToolsOfOneTake() {
		assertEquals("yes", decision("onetake_film", "other"));
		assertEquals("no", decision("bash", "execute"));
		assertEquals("no", decision("rm onetake", "execute"));
	}

	@Test
	void remembersTheChosenAi() {
		List<String> saved = new ArrayList<>();
		Assistants assistants = new Assistants(folder, "", null, (assistant, model) -> saved.add(assistant + " " + model));
		assistants.restore("claude", "haiku");
		assistants.useModel("opus");

		assertEquals("claude", assistants.current().id());
		assertEquals("Opus", assistants.current().modelName());
		assertEquals(List.of("claude opus"), saved);
	}

	private static String decision(String title, String kind) {
		JsonObject request = json("{'id': 1, 'method': 'session/request_permission', 'params': {'toolCall': {'title': '" + title
				+ "', 'kind': '" + kind + "'}, 'options': [{'optionId': 'yes', 'kind': 'allow_once'}, {'optionId': 'no', 'kind': 'reject_once'}]}}");
		return AcpAgent.answerRequest(request).getAsJsonObject("result").getAsJsonObject("outcome").get("optionId").getAsString();
	}

	private static JsonObject update(String update) {
		return json("{'method': 'session/update', 'params': {'update': " + update + "}}");
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject();
	}
}
