package io.github.wrrfsub.onetake.chat;

import java.util.ArrayList;
import java.util.List;

/** What the player and the AI have said. Written by the thread that talks to the AI, read by the screen. */
public final class Conversation {
	public enum Speaker {
		PLAYER, AI, TOOL, PROBLEM
	}

	/** @param subject what a tool is used on, or empty */
	public record Message(Speaker speaker, String text, String subject) {
	}

	private List<Message> messages = List.of();

	/** The same list as long as nothing new was said. */
	public synchronized List<Message> messages() {
		return messages;
	}

	synchronized void add(Speaker speaker, String text) {
		append(new Message(speaker, text, ""));
	}

	synchronized void useTool(String tool, String subject) {
		append(new Message(Speaker.TOOL, tool, subject));
	}

	/** Adds to the last message, or starts a new one if somebody else had the last word. */
	synchronized void continueWith(String text) {
		if (messages.isEmpty() || messages.getLast().speaker() != Speaker.AI) {
			append(new Message(Speaker.AI, text.stripLeading(), ""));
			return;
		}

		List<Message> changed = new ArrayList<>(messages);
		changed.set(changed.size() - 1, new Message(Speaker.AI, messages.getLast().text() + text, ""));
		messages = List.copyOf(changed);
	}

	synchronized void clear() {
		messages = List.of();
	}

	private void append(Message message) {
		List<Message> changed = new ArrayList<>(messages);
		changed.add(message);
		messages = List.copyOf(changed);
	}
}
