package io.github.wrrfsub.onetake.editor;

import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.replay.ReplayEvent;
import io.github.wrrfsub.onetake.replay.ReplayInfo;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.replay.Replays;

/** All recorded replays, to open or delete them. */
public final class ReplaysScreen extends Screen {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final int WIDTH = 480;
	private static final int TOP = 54;
	private static final int BOTTOM = 52;
	private static final int ROW = 42;
	private static final int GAP = 4;
	private static final int TRASH = 34;
	private static final int LEFT_BUTTON = InputConstants.getKey("key.mouse.left").getValue();

	/** @param info null if the file is broken */
	private record Entry(String name, ReplayInfo info) {
		private boolean opens() {
			return info != null && info.protocol() == SharedConstants.getProtocolVersion();
		}
	}

	private final Runnable close;
	private final Replays replays;
	private final Consumer<String> open;
	private final Overlay overlay = new Overlay();
	private final Button folder;
	private final Button leave;
	private final Button back;
	private final Switch always;
	private final List<Entry> entries = new ArrayList<>();
	private String deleting;
	private int scrolled;

	/**
	 * @param close shows what was there before
	 * @param open called with the name of the replay the player chose
	 * @param recordsAlways whether every session is recorded, and {@code toggle} changes that
	 */
	public ReplaysScreen(Runnable close, Replays replays, Consumer<String> open, BooleanSupplier recordsAlways, Runnable toggle) {
		super(text("title"));
		this.close = close;
		this.replays = replays;
		this.open = open;
		this.folder = new Button(overlay, Icon.FOLDER, Component.translatable("onetake.editor.open_folder"), this::openFolder).labelled();
		this.leave = new Button(overlay, Icon.EXIT, text("leave"), this::leave).labelled();
		this.back = new Button(overlay, null, text("back"), this::onClose).labelled();
		this.always = new Switch(text("always"), recordsAlways, toggle);
		load();
	}

	private static Component text(String key) {
		return Component.translatable("onetake.replays." + key);
	}

	private void load() {
		entries.clear();

		try {
			for (String name : replays.names()) {
				entries.add(new Entry(name, read(name)));
			}
		} catch (IOException e) {
			LOGGER.error("OneTake can't list the replays", e);
		}
	}

	private ReplayInfo read(String name) {
		try {
			return replays.info(name);
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("OneTake can't read the replay {}", name, e);
			return null;
		}
	}

	@Override
	protected void init() {
		int left = left();
		int right = left + contentWidth();
		folder.setPosition(right - folder.getWidth(), TOP - 8 - Theme.ROW);
		leave.setPosition(folder.getX() - leave.getWidth() - GAP, folder.getY());
		leave.visible = ReplayWorld.current().isPresent();
		back.setPosition(right - back.getWidth(), height - BOTTOM + 12);
		always.setRectangle(Math.min(230, back.getX() - left - 20), Theme.ROW, left, back.getY());
		List.of(folder, leave, back, always).forEach(this::addRenderableWidget);
	}

	private int contentWidth() {
		return Math.min(WIDTH, width - 32);
	}

	private int left() {
		return (width - contentWidth()) / 2;
	}

	private int listHeight() {
		return height - TOP - BOTTOM;
	}

	private int rowY(int index) {
		return TOP + index * (ROW + GAP) - scrolled;
	}

	private int rowAt(double x, double y) {
		int index = (int) Math.floor((y - TOP + scrolled) / (ROW + GAP));
		boolean inside = x >= left() && x < left() + contentWidth() && y >= TOP && y < TOP + listHeight();
		return inside && index >= 0 && index < entries.size() && y < rowY(index) + ROW ? index : -1;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Type.setScale(minecraft.getWindow().getGuiScale());
		graphics.fill(0, 0, width, height, Theme.PANEL);
		Paint.dot(graphics, left(), folder.getY() + Theme.ROW / 2, 12, Theme.ACCENT);
		Paint.text(graphics, Type.STRONG, getTitle(), left() + 22, folder.getY() + Theme.ROW / 2, Theme.TEXT);
		graphics.enableScissor(0, TOP, width, TOP + listHeight());
		int hovered = rowAt(mouseX, mouseY);

		for (int i = 0; i < entries.size(); i++) {
			draw(graphics, entries.get(i), rowY(i), i == hovered, mouseX);
		}

		graphics.disableScissor();

		if (entries.isEmpty()) {
			Paint.centered(graphics, Type.TEXT, text("none").getString(), width / 2, TOP + listHeight() / 2, Theme.MUTED);
		}
	}

	private void draw(GuiGraphicsExtractor graphics, Entry entry, int y, boolean hovered, int mouseX) {
		int left = left();
		int right = left + contentWidth();
		boolean onTrash = hovered && mouseX >= right - TRASH;
		Paint.rounded(graphics, left, y, right - left, ROW, Theme.RADIUS, hovered ? Theme.HOVERED : Theme.RAISED);
		Paint.icon(graphics, entry.opens() ? Icon.HISTORY : Icon.ALERT, left + 12, y + ROW / 2, entry.opens() ? Theme.MUTED : Theme.BUSY);
		int space = right - TRASH - left - 48;
		String title = entry.info() == null ? entry.name() : entry.info().world() + "  " + length(entry.info());
		Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, title, space), left + 40, y + 14, entry.opens() ? Theme.TEXT : Theme.MUTED);
		Paint.text(graphics, Type.SMALL, Paint.shorten(Type.SMALL, detail(entry), space), left + 40, y + 29, Theme.MUTED);
		boolean asks = entry.name().equals(deleting);

		if (asks) {
			String sure = text("sure").getString();
			Paint.text(graphics, Type.SMALL, sure, right - TRASH - Type.SMALL.width(sure) - 4, y + ROW / 2, Theme.ACCENT);
		}

		if (hovered || asks) {
			Paint.icon(graphics, Icon.TRASH, right - 25, y + ROW / 2, onTrash || asks ? Theme.ACCENT : Theme.MUTED);
		}
	}

	private static String length(ReplayInfo info) {
		int seconds = (int) Math.round(info.seconds());
		return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
	}

	private static String detail(Entry entry) {
		if (entry.info() == null) {
			return text("broken").getString();
		}

		if (!entry.opens()) {
			return Component.translatable("onetake.replays.other_version", entry.info().version()).getString();
		}

		long marks = entry.info().events().stream().filter(event -> event.type() == ReplayEvent.Type.MARK).count();
		String date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(entry.info().recorded()));
		return marks == 0 ? date : date + " · " + Component.translatable("onetake.replays.marks", marks).getString();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		graphics.nextStratum();
		overlay.draw(graphics, mouseX, mouseY, width, height);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int row = event.button() == LEFT_BUTTON ? rowAt(event.x(), event.y()) : -1;

		if (row < 0) {
			deleting = null;
			return super.mouseClicked(event, doubleClick);
		}

		Entry entry = entries.get(row);

		if (event.x() >= left() + contentWidth() - TRASH) {
			delete(entry);
		} else if (entry.opens()) {
			open.accept(entry.name());
		}

		return true;
	}

	/** Asks once before a replay is gone. */
	private void delete(Entry entry) {
		if (!entry.name().equals(deleting)) {
			deleting = entry.name();
			return;
		}

		deleting = null;

		try {
			replays.delete(entry.name());
		} catch (IOException e) {
			LOGGER.error("OneTake can't delete the replay {}", entry.name(), e);
		}

		load();
		mouseScrolled(0, 0, 0, 0);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int overflow = Math.max(0, entries.size() * (ROW + GAP) - listHeight());
		scrolled = Math.clamp((int) (scrolled - scrollY * ROW), 0, overflow);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape() && deleting != null) {
			deleting = null;
			return true;
		}

		return super.keyPressed(event);
	}

	private void openFolder() {
		defaultHandleClickEvent(new ClickEvent.OpenFile(replays.folder()), minecraft, this);
	}

	private void leave() {
		minecraft.disconnectFromWorld(Component.translatable("onetake.replay.leaving"));
	}

	@Override
	public void onClose() {
		close.run();
	}
}
