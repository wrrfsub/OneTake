package io.github.wrrfsub.onetake.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import io.github.wrrfsub.onetake.chat.Conversation;
import io.github.wrrfsub.onetake.replay.ReplayWorld;

/** What the player and the AI wrote, with ideas to click on while it's empty. */
final class ChatPanel extends AbstractWidget {
	private static final int PADDING = 14;
	private static final int SPACING = 14;
	private static final int TOOL_SPACING = 4;
	private static final int LINE = 18;
	private static final int BUBBLE = 10;
	private static final int IDEAS = 4;
	private static final int DOTS = 3;
	private static final double BUBBLE_SHARE = 0.86;

	/** @param top where the text starts, from the top of the whole conversation */
	private record Block(Conversation.Speaker speaker, List<FormattedCharSequence> lines, int width, int top) {
		private int height() {
			return lines.size() * LINE;
		}
	}

	private record Idea(List<FormattedCharSequence> lines, String text, Area area) {
	}

	private final Editor editor;
	private final Consumer<String> send;
	private final Smooth scroll = new Smooth(0.15, 0);
	private List<Conversation.Message> shown = List.of();
	private List<Block> blocks = List.of();
	private int blocksWidth;
	private double scrolledUp;

	ChatPanel(Editor editor, Consumer<String> send) {
		super(0, 0, 0, 0, Component.translatable("onetake.editor.chat"));
		this.editor = editor;
		this.send = send;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		List<Conversation.Message> messages = editor.ai().current().conversation().messages();
		graphics.enableScissor(getX(), getY(), getRight(), getBottom());

		if (messages.isEmpty()) {
			drawIntroduction(graphics, mouseX, mouseY);
		} else {
			drawMessages(graphics, messages);
		}

		graphics.disableScissor();
	}

	private void drawMessages(GuiGraphicsExtractor graphics, List<Conversation.Message> messages) {
		if (messages != shown || blocksWidth != width) {
			shown = messages;
			blocksWidth = width;
			blocks = arrange(messages);
		}

		boolean busy = editor.ai().current().isBusy();
		int end = blocks.isEmpty() ? 0 : blocks.getLast().top() + blocks.getLast().height();
		int total = PADDING + end + (busy ? LINE + SPACING : 0) + PADDING;
		scrolledUp = Math.clamp(scrolledUp, 0, Math.max(0, total - height));
		int offset = getY() + PADDING + Math.min(0, height - total) + (int) Math.round(scroll.follow(scrolledUp));

		for (Block block : blocks) {
			int y = offset + block.top();

			if (y < getBottom() + BUBBLE && y + block.height() > getY() - BUBBLE) {
				drawBlock(graphics, block, y);
			}
		}

		if (busy) {
			int middle = offset + end + (blocks.isEmpty() ? 0 : SPACING) + LINE / 2;
			drawWaiting(graphics, middle);

			if (editor.ai().current().isSilent()) {
				Paint.text(graphics, Type.SMALL, Component.translatable("onetake.editor.ai.silent"), getX() + PADDING + 44, middle, Theme.BUSY);
			}
		}
	}

	private void drawBlock(GuiGraphicsExtractor graphics, Block block, int y) {
		int x = getX() + PADDING;
		int color = Theme.TEXT;
		Type type = Type.TEXT;

		switch (block.speaker()) {
			case PLAYER -> {
				x = getRight() - PADDING - block.width() - BUBBLE;
				Paint.rounded(graphics, x - BUBBLE, y - 6, block.width() + 2 * BUBBLE, block.height() + 12, 10, 0xFF2E2E3A);
			}
			case TOOL -> {
				Paint.icon(graphics, Icon.WRENCH, x, y + LINE / 2, Theme.FAINT);
				x += 24;
				color = Theme.MUTED;
				type = Type.SMALL;
			}
			case PROBLEM -> {
				Paint.rounded(graphics, x, y - 6, width - 2 * PADDING, block.height() + 12, 8, 0xFF2D1A1B);
				Paint.icon(graphics, Icon.ALERT, x + 9, y + LINE / 2, Theme.ACCENT_HOVERED);
				x += 34;
				color = 0xFFF3C9C6;
			}
			case AI -> {
			}
		}

		for (int i = 0; i < block.lines().size(); i++) {
			Paint.text(graphics, type, block.lines().get(i), x, y + i * LINE + LINE / 2, color);
		}
	}

	private void drawWaiting(GuiGraphicsExtractor graphics, int middle) {
		double time = System.currentTimeMillis() / 180.0;

		for (int i = 0; i < DOTS; i++) {
			double light = 0.5 + 0.5 * Math.sin(time - i * 0.9);
			Paint.dot(graphics, getX() + PADDING + i * 11, middle, 6, Paint.mixed(Theme.HOVERED, Theme.MUTED, light));
		}
	}

	private List<Block> arrange(List<Conversation.Message> messages) {
		List<Block> arranged = new ArrayList<>();
		int top = 0;
		Conversation.Speaker last = null;

		for (Conversation.Message message : messages) {
			if (message.text().isBlank()) {
				continue;
			}

			Conversation.Speaker speaker = message.speaker();
			boolean tool = speaker == Conversation.Speaker.TOOL;
			int space = width - 2 * PADDING;
			int available = switch (speaker) {
				case PLAYER -> (int) (space * BUBBLE_SHARE) - 2 * BUBBLE;
				case AI -> space;
				case TOOL -> space - 24;
				case PROBLEM -> space - 44;
			};

			String text = tool ? describeTool(message) : plain(message.text());
			List<FormattedCharSequence> lines = (tool ? Type.SMALL : Type.TEXT).font().split(Component.literal(text), available);
			int widest = lines.stream().mapToInt(Type.TEXT.font()::width).max().orElse(0);

			if (last != null) {
				boolean bubble = speaker == Conversation.Speaker.PLAYER || last == Conversation.Speaker.PLAYER;
				top += tool && last == speaker ? TOOL_SPACING : bubble ? SPACING + 8 : SPACING;
			}

			arranged.add(new Block(speaker, lines, widest, top));
			top += lines.size() * LINE;
			last = speaker;
		}

		return arranged;
	}

	/** AIs like Markdown, but nobody can read it here. */
	private static String plain(String text) {
		return text.strip().replaceAll("\\*\\*|`|(?m)^#+ ", "").replaceAll("(?m)^\\* ", "- ");
	}

	private static String describeTool(Conversation.Message message) {
		String key = "onetake.tool." + message.text();

		if (!Language.getInstance().has(key)) {
			return message.text();
		}

		String action = Component.translatable(key).getString();
		return message.subject().isEmpty() ? action : action + ": " + message.subject();
	}

	private void drawIntroduction(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = getX() + PADDING;
		int y = getY() + PADDING;
		Paint.icon(graphics, Icon.SPARKLES, x, y + 8, Theme.ACCENT);
		Paint.text(graphics, Type.STRONG, Component.translatable("onetake.editor.chat_title"), x + 24, y + 8, Theme.TEXT);
		y += 28;

		for (FormattedCharSequence line : introduction()) {
			Paint.text(graphics, Type.TEXT, line, x, y + LINE / 2, Theme.MUTED);
			y += LINE;
		}

		for (Idea idea : ideas()) {
			Area area = idea.area();
			Paint.rounded(graphics, area.x(), area.y(), area.width(), area.height(), 8,
					isHovered() && area.contains(mouseX, mouseY) ? Theme.HOVERED : Theme.RAISED);

			for (int i = 0; i < idea.lines().size(); i++) {
				Paint.text(graphics, Type.TEXT, idea.lines().get(i), area.x() + 12, area.y() + 8 + i * LINE + LINE / 2, Theme.TEXT);
			}
		}
	}

	private List<FormattedCharSequence> introduction() {
		String name = editor.ai().current().name();
		return Type.TEXT.font().split(Component.translatable("onetake.editor.chat_introduction", name), width - 2 * PADDING);
	}

	private List<Idea> ideas() {
		List<Idea> ideas = new ArrayList<>();
		int y = getY() + PADDING + 28 + introduction().size() * LINE + 14;

		for (int i = 1; i <= IDEAS; i++) {
			String text = Component.translatable((ReplayWorld.current().isPresent() ? "onetake.editor.replay_idea." : "onetake.editor.idea.") + i).getString();
			List<FormattedCharSequence> lines = Type.TEXT.font().split(Component.literal(text), width - 2 * PADDING - 24);
			int ideaHeight = lines.size() * LINE + 16;
			ideas.add(new Idea(lines, text, new Area(getX() + PADDING, y, width - 2 * PADDING, ideaHeight)));
			y += ideaHeight + 6;
		}

		return ideas;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (editor.ai().current().conversation().messages().isEmpty()) {
			ideas().stream().filter(idea -> idea.area().contains(event.x(), event.y())).findFirst()
					.ifPresent(idea -> send.accept(idea.text()));
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scrolledUp += scrollY * 3 * LINE;
		return true;
	}

	/** Shows what was said last. */
	void scrollDown() {
		scrolledUp = 0;
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
