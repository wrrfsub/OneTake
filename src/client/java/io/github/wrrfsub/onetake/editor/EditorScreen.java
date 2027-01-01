package io.github.wrrfsub.onetake.editor;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.acting.Cast;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.chat.Assistant;
import io.github.wrrfsub.onetake.mcp.McpServer;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.scene.Permission;
import io.github.wrrfsub.onetake.sound.Song;
import io.github.wrrfsub.onetake.studio.Atmosphere;
import io.github.wrrfsub.onetake.studio.Bursts;
import io.github.wrrfsub.onetake.studio.Particles;
import io.github.wrrfsub.onetake.studio.Studio;

/** The editor: the live picture in the middle, the timeline below, settings on the left and the AI on the right. */
public final class EditorScreen extends Screen implements Studio.Monitor {
	private static final int HEADER = 44;
	private static final int TOOLBAR = 42;
	private static final int INSPECTOR = 270;
	private static final int CHAT = 344;
	private static final int NARROW = 1150;
	private static final double COMFORTABLE_HEIGHT = 1080;
	private static final int SHORT_VIDEO_LIST = 12;
	private static final double TIMELINE_SHARE = 0.25;
	private static final double LARGEST_TIMELINE = 0.5;
	private static final int GRIP = 4;
	/** How high the timeline is, or 0 as long as the player hasn't chosen. It stays like this until the game is closed. */
	private static int timelineHeight;
	private static final long MINUTE = 60_000;
	private static final int LEFT_BUTTON = key("key.mouse.left");
	private static final int RIGHT_BUTTON = key("key.mouse.right");
	private static final int WRITE = key("key.keyboard.enter");
	private static final int PLAY = key("key.keyboard.space");
	private static final int UNDO = key("key.keyboard.z");
	private static final int REDO = key("key.keyboard.y");
	private static final int DUPLICATE = key("key.keyboard.d");
	private static final int COPY = key("key.keyboard.c");
	private static final int PASTE = key("key.keyboard.v");
	private static final int ALL = key("key.keyboard.a");
	private static final int LEFT = key("key.keyboard.left");
	private static final int RIGHT = key("key.keyboard.right");

	private final Editor editor;
	private final Overlay overlay = new Overlay();
	private final WorldPicture picture = new WorldPicture();
	private final CardPicture card;
	private final MouseLock mouse = new MouseLock();
	private ClientLevel level;
	private Atmosphere atmosphere;
	private Cast cast;
	private Bursts bursts;
	private Particles particles;
	private final Set<KeyMapping> held = new HashSet<>();
	private final Viewport viewport;
	private final Filmstrips strips;
	private final Timeline timeline;
	private final ReplayBar replayBar;
	private final Inspector inspector;
	private final ChatPanel chat;
	private final TextBox message;
	private final Button projects;
	private final Button undo;
	private final Button redo;
	private final Button replays;
	private final Button videos;
	private final Button makeVideo;
	private final Button stopFilming;
	private final Button help;
	private final Button showChat;
	private final Button start;
	private final Button previousKey;
	private final Button play;
	private final Button nextKey;
	private final Button loop;
	private final Button pace;
	private final Button keyframe;
	private final Button newShot;
	private final Button moves;
	private final Button players;
	private final Button split;
	private final Button duplicate;
	private final Button delete;
	private final Button music;
	private final Button markers;
	private final Button snapping;
	private final Button zoomOut;
	private final Button zoomIn;
	private final Button showAll;
	private final Button guides;
	private final Button fullPicture;
	private final Button chooseAi;
	private final Button newChat;
	private final Button send;
	private final Map<Integer, Runnable> shortcuts;
	/** What the mouse was pressed on. The screen has no focus for it, so that the keys keep working. */
	private GuiEventListener pressed;
	private boolean looking;
	private boolean resizing;
	/** Whether the player gets to type the title in the next frame, after the click that asked for it has done everything else. */
	private boolean writing;
	private int shownBefore = -1;
	private boolean wasFilming;
	private boolean chatHidden;
	private boolean onlyPicture;

	public EditorScreen(Editor editor) {
		super(text("title"));
		this.editor = editor;
		enterWorld(Minecraft.getInstance().level);
		this.card = new CardPicture(editor.production());
		this.viewport = new Viewport(editor, picture, card);
		this.strips = new Filmstrips(editor);
		this.timeline = new Timeline(editor, overlay, strips, this::writeText, this::openMusic);
		this.replayBar = new ReplayBar(editor, overlay);
		this.inspector = new Inspector(editor, overlay, () -> open(editor.library().media()));
		this.chat = new ChatPanel(editor, this::send);
		this.message = new TextBox(text("message"), text("message.hint"), this::sendMessage);
		this.projects = button(null, "projects", this::openProjects, "").labelled().opening();
		this.undo = button(Icon.UNDO, "undo", editor.workspace()::undo, "Ctrl+Z");
		this.redo = button(Icon.REDO, "redo", editor.workspace()::redo, "Ctrl+Y");
		this.replays = button(Icon.HISTORY, "replays", editor::showReplays, "").labelled();
		this.videos = button(Icon.FOLDER, "videos", this::openVideos, "").labelled();
		this.makeVideo = button(Icon.CLAPPER, "make_video", editor::makeVideo, "").labelled().accented().explained(text("make_video.explained"), "");
		this.stopFilming = button(Icon.STOP, "stop", this::stopFilming, "").labelled().accented();
		this.help = button(Icon.KEYBOARD, "shortcuts", this::openHelp, "H");
		this.showChat = button(Icon.PANEL, "toggle_chat", () -> chatHidden = !chatHidden, "C").lit(() -> !chatHidden);
		this.start = button(Icon.START, "to_start", () -> editor.seek(0), "Home");
		this.previousKey = button(Icon.PREVIOUS, "previous_keyframe", () -> editor.jumpToKeyframe(false), "Up");
		this.play = button(Icon.PLAY, "play", editor::togglePlaying, "Space").filled();
		this.nextKey = button(Icon.NEXT, "next_keyframe", () -> editor.jumpToKeyframe(true), "Down");
		this.loop = button(Icon.LOOP, "loop", editor::toggleLooping, "L").lit(editor::isLooping);
		this.pace = button(Icon.GAUGE, "pace", this::openPaces, "").labelled().opening();
		this.keyframe = button(Icon.KEYFRAME, "keyframe", editor::setKeyframe, "K").labelled().explained(text("keyframe.explained"), "K");
		this.newShot = button(Icon.PLUS, "new_shot", editor::addShot, "N").labelled().explained(text("new_shot.explained"), "N");
		this.moves = button(Icon.ORBIT, "moves", this::openMoves, "").labelled().opening().explained(text("moves.explained"), "");
		this.players = button(Icon.USERS, "players", this::openPlayers, "").labelled().opening().explained(text("players.explained"), "");
		this.split = button(Icon.SCISSORS, "split", editor::split, "X");
		this.duplicate = button(Icon.COPY, "duplicate", editor::duplicate, "Ctrl+D");
		this.delete = button(Icon.TRASH, "delete", editor::delete, "Del");
		this.music = button(Icon.MUSIC, "music", this::openMusic, "").labelled().opening();
		this.markers = button(Icon.FLAG, "marker", editor::toggleMarker, "M");
		this.snapping = button(Icon.MAGNET, "snapping", editor::toggleSnapping, "").lit(editor::isSnapping);
		this.zoomOut = button(Icon.ZOOM_OUT, "zoom_out", () -> zoomTimeline(-1), "-");
		this.zoomIn = button(Icon.ZOOM_IN, "zoom_in", () -> zoomTimeline(1), "+");
		this.showAll = button(Icon.FIT, "show_all", timeline.scale()::showAll, "0");
		this.guides = button(Icon.GRID, "guides", viewport::toggleGuides, "G").lit(viewport::hasGuides);
		this.fullPicture = button(Icon.MAXIMIZE, "full_picture", () -> onlyPicture = !onlyPicture, "F");
		this.chooseAi = button(null, "choose_ai", this::openAis, "").labelled().opening();
		this.newChat = button(Icon.RESTART, "new_chat", () -> editor.ai().current().startOver(), "");
		this.send = button(Icon.SEND, "send", this::sendOrStop, "Enter").accented();
		this.shortcuts = Map.ofEntries(
				Map.entry(PLAY, editor::togglePlaying),
				Map.entry(key("key.keyboard.k"), editor::setKeyframe),
				Map.entry(key("key.keyboard.n"), editor::addShot),
				Map.entry(key("key.keyboard.delete"), editor::delete),
				Map.entry(key("key.keyboard.backspace"), editor::delete),
				Map.entry(key("key.keyboard.home"), () -> editor.seek(0)),
				Map.entry(key("key.keyboard.end"), () -> editor.seek(editor.project().seconds())),
				Map.entry(key("key.keyboard.up"), () -> editor.jumpToKeyframe(false)),
				Map.entry(key("key.keyboard.down"), () -> editor.jumpToKeyframe(true)),
				Map.entry(key("key.keyboard.x"), editor::split),
				Map.entry(key("key.keyboard.l"), editor::toggleLooping),
				Map.entry(key("key.keyboard.m"), editor::toggleMarker),
				Map.entry(key("key.keyboard.b"), editor::fitToBeat),
				Map.entry(key("key.keyboard.left.bracket"), () -> editor.trim(true)),
				Map.entry(key("key.keyboard.right.bracket"), () -> editor.trim(false)),
				Map.entry(key("key.keyboard.minus"), () -> zoomTimeline(-1)),
				Map.entry(key("key.keyboard.equal"), () -> zoomTimeline(1)),
				Map.entry(key("key.keyboard.0"), timeline.scale()::showAll),
				Map.entry(key("key.keyboard.g"), viewport::toggleGuides),
				Map.entry(key("key.keyboard.f"), () -> onlyPicture = !onlyPicture),
				Map.entry(key("key.keyboard.c"), () -> chatHidden = !chatHidden),
				Map.entry(key("key.keyboard.h"), this::openHelp),
				Map.entry(key("key.keyboard.tab"), () -> onlyPicture = !onlyPicture));
		editor.open(Editor.playerView(minecraft));
	}

	private void enterWorld(ClientLevel level) {
		this.level = level;
		atmosphere = new Atmosphere(level);
		cast = new Cast(level);
		bursts = new Bursts(level);
	}

	private Button button(Icon icon, String name, Runnable action, String shortcut) {
		Component label = text(name);
		return new Button(overlay, icon, label, action).explained(label, shortcut);
	}

	@Override
	public void added() {
		super.added();
		Studio.get().setMonitor(this);
		particles = new Particles();
	}

	@Override
	public void removed() {
		stopLooking();
		setFocused(null);
		Studio.get().setMonitor(null);
		particles.close();
		editor.close();
		picture.close();
		card.close();
		strips.close();

		if (minecraft.level == level) {
			atmosphere.close();
			cast.close();
			bursts.close();
		}

		minecraft.resizeGui();
	}

	@Override
	protected void init() {
		List.of(viewport, replayBar, timeline).forEach(this::addRenderableWidget);
		inspector.widgets().forEach(this::addRenderableWidget);
		List.of(projects, undo, redo, replays, videos, makeVideo, stopFilming, help, showChat, start, previousKey, play, nextKey, loop, pace, keyframe, newShot,
				moves, players, split, duplicate, delete, music, markers, snapping, zoomOut, zoomIn, showAll, guides, fullPicture, chat, chooseAi, newChat, message, send).forEach(this::addRenderableWidget);
	}

	private boolean showsChat() {
		return !chatHidden && !onlyPicture;
	}

	private void arrange() {
		boolean narrow = width < NARROW;
		boolean inReplay = ReplayWorld.current().isPresent();
		int timelineSize = timelineSize();
		int bottom = height - TOOLBAR - (onlyPicture ? 0 : timelineSize) - (inReplay ? ReplayBar.HEIGHT : 0);
		int top = onlyPicture ? 0 : HEADER;
		int left = onlyPicture ? 0 : narrow ? INSPECTOR - 40 : INSPECTOR;
		int right = width - (showsChat() ? narrow ? CHAT - 54 : CHAT : 0);
		viewport.setMargin(onlyPicture ? 0 : 12);
		viewport.setRectangle(right - left, bottom - top, left, top);
		timeline.setRectangle(width, timelineSize, 0, height - timelineSize);
		timeline.visible = !onlyPicture;
		replayBar.setRectangle(width, ReplayBar.HEIGHT, 0, bottom + TOOLBAR);
		replayBar.visible = inReplay;
		pace.visible = inReplay && editor.isBrowsing();

		List<Button> header = List.of(projects, undo, redo, replays, videos, help, showChat);
		header.forEach(button -> button.visible = !onlyPicture);
		int headerY = (HEADER - Theme.ROW) / 2;
		row(112, headerY, projects, undo, redo);
		makeVideo.setPosition(width - makeVideo.getWidth() - 10, headerY);
		stopFilming.setPosition(width - stopFilming.getWidth() - 10, headerY);
		row(makeVideo.getX() - videos.getWidth() - help.getWidth() - showChat.getWidth() - replays.getWidth() - 24, headerY, help, showChat, replays, videos);

		int toolY = bottom + (TOOLBAR - Theme.ROW) / 2;
		int playbackX = (width - 5 * Theme.ROW) / 2;
		row(playbackX, toolY, start, previousKey, play, nextKey, loop, pace);
		row(14, toolY, keyframe, newShot, moves, players, split, duplicate, delete);
		List.of(split, duplicate, delete).forEach(button -> button.visible = button.getRight() < playbackX - 8);
		int endX = width - fullPicture.getWidth() - 10;
		fullPicture.setPosition(endX, toolY);
		guides.setPosition(endX - guides.getWidth() - 4, toolY);
		music.setPosition(guides.getX() - music.getWidth() - 8, toolY);
		row(music.getX() - 5 * (Theme.ROW + 4) - 8, toolY, markers, snapping, zoomOut, showAll, zoomIn);
		List.of(markers, snapping, zoomOut, showAll, zoomIn).forEach(button -> button.visible = !onlyPicture && button.getX() > loop.getRight() + 130);

		boolean chatVisible = showsChat();
		List.<AbstractWidget>of(chat, chooseAi, newChat, message, send).forEach(widget -> widget.visible = chatVisible);
		int chatWidth = width - right;
		newChat.setPosition(width - newChat.getWidth() - 10, HEADER + 8);
		chooseAi.setPosition(right + 10, HEADER + 8);
		message.fit(right + 10, bottom - 10, Math.max(100, chatWidth - 20), 44);
		send.setPosition(message.getRight() - send.getWidth() - 5, message.getBottom() - send.getHeight() - 4);
		int chatTop = HEADER + Theme.ROW + 16;
		chat.setRectangle(chatWidth, message.getY() - chatTop - 6, right, chatTop);
	}

	private static void row(int x, int y, Button... buttons) {
		for (Button button : buttons) {
			button.setPosition(x, y);
			x += button.getWidth() + 4;
		}
	}

	/** Keeps the editor at a size that fits everything, whatever the player uses in the game. */
	@Override
	public void beginFrame() {
		Window window = minecraft.getWindow();
		int scale = Math.max(1, (int) Math.round(window.getHeight() / COMFORTABLE_HEIGHT));

		if (window.getGuiScale() != scale || window.getGuiScaledWidth() != width || window.getGuiScaledHeight() != height) {
			window.setGuiScale(scale);
			resize(window.getGuiScaledWidth(), window.getGuiScaledHeight());
		}

		Type.setScale(scale);
		updateButtons();
		arrange();
		boolean filming = Studio.get().isFilming();
		picture.prepare(filming ? Studio.get().filmWidth() : pictureWidth(), filming ? Studio.get().filmHeight() : pictureHeight());
		card.prepare(editor.now().map(Project.Moment::shot).orElse(null), pictureWidth(), pictureHeight());
		double seconds = editor.advance();

		if (writing && editor.selectedShot() >= 0) {
			setFocused(inspector.openTitle());
		}

		writing = false;
		strips.prepare(!editor.isPlaying() && !looking && held.isEmpty() && !timeline.isDragging() && overlay.menu() == null && !onlyPicture);

		if (wasFilming && !filming) {
			editor.forgetTakes();
		}

		wasFilming = filming;

		if (filming) {
			cast.close();
			return;
		}

		if (minecraft.level != level) {
			enterWorld(minecraft.level);
		}

		fly(seconds);
		editor.pictured().ifPresent(now -> atmosphere.set(now.shot().weather(), now.shot().timeOfDayAt(now.second())));

		if (Permission.filmingProblem(minecraft).isPresent()) {
			onClose();
		}
	}

	@Override
	public void placeCast() {
		editor.place(cast);

		if (editor.isPlaying()) {
			editor.now().ifPresent(now -> bursts.show(now.shot().effects().bursts(), now.second()));
		}
	}

	@Override
	public CameraPose pose() {
		return editor.pose();
	}

	@Override
	public boolean showsPlayer() {
		return editor.pictured().map(Project.Moment::shot).map(Shot::showPlayer).orElse(true);
	}

	/** One pixel of the world is one pixel on the screen, so the picture is sharp and nothing is drawn for nothing. */
	@Override
	public int pictureWidth() {
		return Math.max(16, viewport.frame().width() * minecraft.getWindow().getGuiScale());
	}

	@Override
	public int pictureHeight() {
		return Math.max(16, viewport.frame().height() * minecraft.getWindow().getGuiScale());
	}

	@Override
	public void show(RenderTarget target) {
		if (Studio.get().isFilming()) {
			picture.copy(target);
			return;
		}

		strips.watch(target);

		if (strips.isPeeking()) {
			return;
		}

		editor.now().ifPresent(now -> picture.tint(target, now.shot().effects().look()));
		int shown = editor.now().map(Project.Moment::index).orElse(-1);

		if (!editor.isPlaying()) {
			picture.forget();
		} else if (shown > 0 && shown == shownBefore + 1) {
			picture.keepFor(shown);
		}

		shownBefore = shown;
		picture.copy(target);
	}

	private void fly(double seconds) {
		Options options = minecraft.options;
		Vec3 direction = new Vec3(
				axis(options.keyRight, options.keyLeft),
				looking ? axis(options.keyJump, options.keyShift) : 0,
				axis(options.keyUp, options.keyDown));

		if (direction.lengthSqr() > 0 || held.contains(options.keyInventory) || held.contains(options.keyDrop)) {
			editor.startFlying();
		}

		if (editor.isFlying()) {
			editor.camera().fly(direction, axis(options.keyInventory, options.keyDrop), held.contains(options.keySprint), seconds);
		}
	}

	private int axis(KeyMapping positive, KeyMapping negative) {
		return (held.contains(positive) ? 1 : 0) - (held.contains(negative) ? 1 : 0);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Menu menu = overlay.menu();
		boolean covered = looking || menu != null;
		super.extractRenderState(graphics, covered ? -1 : mouseX, covered ? -1 : mouseY, partialTick);
		graphics.nextStratum();
		overlay.draw(graphics, mouseX, mouseY, width, height);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, width, height, Theme.PANEL);

		if (onlyPicture) {
			inspector.hide();
		} else {
			drawHeader(graphics);
			inspector.draw(graphics, new Area(16, HEADER + 8, viewport.getX() - 32, viewport.getHeight() - 16));
		}

		drawToolbar(graphics);

		if (showsChat()) {
			graphics.fill(chat.getX(), HEADER, chat.getX() + 1, viewport.getBottom(), Theme.LINE);
			drawAiState(graphics);
		}
	}

	private void drawHeader(GuiGraphicsExtractor graphics) {
		graphics.fill(0, HEADER - 1, width, HEADER, Theme.LINE);
		Paint.dot(graphics, 17, HEADER / 2, 12, Theme.ACCENT);
		Paint.text(graphics, Type.STRONG, "OneTake", 38, HEADER / 2, Theme.TEXT);
		projects.show(null, Component.literal(Paint.shorten(Type.TEXT, nameOf(editor.project()), 140)));
		String status = editor.status().getString();

		if (!status.isEmpty()) {
			int x = redo.getRight() + 16;
			int space = help.getX() - x - 40;
			Paint.dot(graphics, x, HEADER / 2, 6, editor.isWorking() ? Theme.BUSY : Theme.FAINT);
			Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, status, space), x + 14, HEADER / 2, editor.isWorking() ? Theme.TEXT : Theme.MUTED);
		}
	}

	private void drawToolbar(GuiGraphicsExtractor graphics) {
		int top = viewport.getBottom();
		graphics.fill(0, top, width, top + 1, resizing ? Theme.ACCENT : Theme.LINE);
		String now = String.format(Locale.ROOT, "%05.2f", editor.playhead());
		String all = String.format(Locale.ROOT, "/ %05.2f", editor.project().seconds());
		int x = (pace.visible ? pace : loop).getRight() + 14;
		int middle = play.getY() + play.getHeight() / 2;

		int end = markers.visible ? markers.getX() : music.getX();

		if (x + 100 < end) {
			Paint.text(graphics, Type.STRONG, now, x, middle, Theme.TEXT);
			Paint.text(graphics, Type.TEXT, all, x + Type.STRONG.width(now) + 6, middle, Theme.MUTED);
		}

		int hintX = x + 120;
		String hint = text(looking ? "hint.looking" : "hint").getString();

		if (hintX + Type.SMALL.width(hint) + 12 < end) {
			Paint.text(graphics, Type.SMALL, hint, hintX, middle, Theme.FAINT);
		}
	}

	private void drawAiState(GuiGraphicsExtractor graphics) {
		Assistant ai = editor.ai().current();
		int color = !ai.isInstalled() ? Theme.ACCENT : ai.isBusy() ? Theme.BUSY : Theme.GOOD;
		Paint.dot(graphics, chooseAi.getRight() + 10, chooseAi.getY() + chooseAi.getHeight() / 2, 8, color);
		String state = text(!ai.isInstalled() ? "ai.missing" : ai.isBusy() ? "ai.busy" : "ai.ready").getString();
		int x = chooseAi.getRight() + 24;

		if (x + Type.SMALL.width(state) < newChat.getX() - 4) {
			Paint.text(graphics, Type.SMALL, state, x, chooseAi.getY() + chooseAi.getHeight() / 2, Theme.MUTED);
		}
	}

	private void updateButtons() {
		Project project = editor.project();
		boolean filming = Studio.get().isFilming();
		boolean empty = project.shots().isEmpty();
		undo.active = editor.workspace().canUndo();
		redo.active = editor.workspace().canRedo();
		makeVideo.visible = !filming && !onlyPicture;
		makeVideo.active = !empty && !editor.isWorking();
		stopFilming.visible = filming && !onlyPicture;
		List.of(start, previousKey, nextKey, split, duplicate).forEach(button -> button.active = !empty && !filming);
		play.active = (!empty || editor.isBrowsing()) && !filming;
		pace.show(Icon.GAUGE, Component.literal(paceLabel(editor.browsingSpeed())));
		play.show(editor.isPlaying() ? Icon.PAUSE : Icon.PLAY, text("play"));
		List.of(newShot, keyframe, moves, players).forEach(button -> button.active = !filming);
		delete.active = editor.selectedShot() >= 0;
		List.of(projects, markers).forEach(button -> button.active = !filming);
		music.show(Icon.MUSIC, project.music() == null ? text("music") : Component.literal(Paint.shorten(Type.TEXT, project.music(), 130)));
		fullPicture.show(onlyPicture ? Icon.MINIMIZE : Icon.MAXIMIZE, text("full_picture"));

		Assistant ai = editor.ai().current();
		String model = ai.modelName();
		chooseAi.show(null, Component.literal(Paint.shorten(Type.TEXT, model.isEmpty() ? ai.name() : ai.name() + " · " + model, CHAT - 170)));
		boolean busy = ai.isBusy();
		send.show(busy ? Icon.STOP : Icon.SEND, Component.empty());
		send.active = busy || !message.value().isBlank();
	}

	private void openMoves() {
		Menu menu = new Menu().above(moves.getX(), moves.getY() - 6).heading(text("moves.heading"));

		for (Move move : Move.values()) {
			menu.action(move.icon(), move.label(), String.format(Locale.ROOT, "%.0fs", move.seconds()), () -> editor.addMove(move));
		}

		overlay.open(menu);
	}

	private static String paceLabel(double speed) {
		return speed < 1 ? speed + "x" : String.format(Locale.ROOT, "%.0fx", speed);
	}

	private void openPaces() {
		Menu menu = new Menu().above(pace.getX(), pace.getY() - 6);

		for (double speed : new double[] {8, 4, 2, 1, 0.5, 0.25, 0.1}) {
			menu.choice(Component.literal(paceLabel(speed)), "", speed == editor.browsingSpeed(), () -> editor.setBrowsingSpeed(speed));
		}

		overlay.open(menu);
	}

	private void openPeople() {
		Menu menu = new Menu().above(players.getX(), players.getY() - 6).heading(text("follow.heading"));

		for (String name : Editor.people()) {
			menu.action(Icon.USER, Component.literal(name), "", () -> openAngles(name));
		}

		overlay.open(menu);
	}

	private void openAngles(String name) {
		Menu menu = new Menu().above(players.getX(), players.getY() - 6).heading(Component.translatable("onetake.editor.follow_name", name));

		for (Angle angle : Angle.values()) {
			menu.action(Icon.CAMERA, angle.label(), "", () -> editor.follow(name, angle));
		}

		overlay.open(menu);
	}

	private void openPlayers() {
		if (ReplayWorld.current().isPresent()) {
			openPeople();
			return;
		}

		Menu menu = new Menu().above(players.getX(), players.getY() - 6)
				.action(Icon.RECORD, text("record_me"), "", this::recordPlayer);
		List<String> performances = editor.performances();

		if (!performances.isEmpty()) {
			menu.divider().heading(text("players.heading"));
			performances.forEach(name -> menu.choice(Component.literal(name), length(name), editor.hasRole(name), () -> editor.toggleRole(name)));
		}

		overlay.open(menu);
	}

	private String length(String performance) {
		return editor.library().performance(performance).stream().findFirst().map(found -> String.format(Locale.ROOT, "%.0fs", found.seconds())).orElse("");
	}

	private void recordPlayer() {
		editor.startRecording();
		onClose();
	}

	private void openMusic() {
		String current = editor.project().music();
		List<String> songs = editor.songs();
		Menu menu = new Menu().above(music.getX(), music.getY() - 6)
				.choice(text("silent"), "", current == null, () -> editor.useMusic(null));

		for (String song : songs) {
			menu.choice(Component.literal(song), "", song.equals(current), () -> editor.useMusic(song));
		}

		menu.divider().heading(text("write_music"));

		for (Song.Mood mood : Song.Mood.values()) {
			menu.action(Icon.SPARKLES, text("mood." + mood.name().toLowerCase(Locale.ROOT)), "", () -> editor.writeMusic(mood));
		}

		menu.divider().action(Icon.FOLDER, text("add_music"), "", () -> open(editor.library().media()));
		overlay.open(menu);
	}

	private static String nameOf(Project project) {
		return project.name() == null || project.name().isBlank() ? text("no_name").getString() : project.name();
	}

	private void openProjects() {
		Menu menu = new Menu().at(projects.getX(), projects.getBottom() + 6).heading(text("projects.heading"));

		for (Workspace.Entry entry : editor.workspace().projects()) {
			menu.choice(Component.literal(nameOf(entry.project())), String.format(Locale.ROOT, "%.0fs", entry.project().seconds()), entry.isOpen(), () -> editor.use(entry));
		}

		menu.divider()
				.action(Icon.NEW, text("projects.new"), "", () -> editor.createProject(false))
				.action(Icon.COPY, text("projects.copy"), "", () -> editor.createProject(true))
				.action(Icon.TRASH, text("projects.remove"), "", this::askToRemove);
		overlay.open(menu);
	}

	private void askToRemove() {
		overlay.open(new Menu().at(projects.getX(), projects.getBottom() + 6)
				.heading(Component.translatable("onetake.editor.projects.sure", nameOf(editor.project())))
				.action(Icon.TRASH, text("projects.remove"), "", editor::removeProject)
				.action(Icon.UNDO, text("projects.keep"), "", overlay::close));
	}

	private void writeText() {
		writing = editor.selectedShot() >= 0;
	}

	private void zoomTimeline(double steps) {
		timeline.scale().zoom(steps, timeline.scale().x(editor.playhead()));
	}

	private int timelineSize() {
		int most = Math.max(Timeline.LOWEST, (int) (height * LARGEST_TIMELINE));
		return Math.clamp(timelineHeight == 0 ? (int) (height * TIMELINE_SHARE) : timelineHeight, Timeline.LOWEST, most);
	}

	private void openVideos() {
		List<Path> files = editor.videos();
		Menu menu = new Menu().at(videos.getX(), videos.getBottom() + 6).heading(text(files.isEmpty() ? "no_videos" : "your_videos"));

		for (Path file : files.stream().limit(SHORT_VIDEO_LIST).toList()) {
			menu.action(Icon.FILM, Component.literal(file.getFileName().toString()), age(file.toFile().lastModified()), () -> open(file));
		}

		menu.divider().action(Icon.FOLDER, text("open_folder"), "", () -> open(editor.library().videos()));
		overlay.open(menu);
	}

	private void openAis() {
		Assistant current = editor.ai().current();
		Menu menu = new Menu().at(chooseAi.getX(), chooseAi.getBottom() + 6).heading(text("your_ais"));

		for (Assistant ai : editor.ai().all()) {
			boolean installed = ai.isInstalled();
			menu.choice(Component.literal(ai.name()), installed ? "" : text("not_installed").getString(), ai == current,
					installed ? () -> editor.ai().use(ai) : null);
		}

		if (!current.models().isEmpty()) {
			menu.divider().heading(Component.translatable("onetake.editor.models_of", current.name()));

			for (Assistant.Model model : current.models()) {
				menu.choice(Component.literal(model.name()), "", model.id().equals(current.model()), () -> editor.ai().useModel(model.id()));
			}
		}

		Optional<McpServer.Guest> guest = editor.guest();
		menu.divider().heading(text("other_ais"));

		if (guest.isPresent()) {
			menu.action(Icon.CHECK, Component.literal(guest.get().name()), age(guest.get().millis()), null);
		} else {
			menu.action(Icon.PLUS, text("connect_ai"), "/onetake connect", null);
		}

		overlay.open(menu);
	}

	private void openHelp() {
		Menu menu = new Menu().at(help.getX(), help.getBottom() + 6).heading(text("shortcuts"));
		String[][] keys = {{"fly", "WASD"}, {"look_around", "Right mouse"}, {"fly_up", "Space / Shift"}, {"faster", "Scroll"}, {"lean", "Q / E"}, {"keyframe", "K"},
				{"new_shot", "N"}, {"play", "Space"}, {"split", "X"}, {"trim_start", "["}, {"trim_end", "]"}, {"select_more", "Ctrl / Shift + click"}, {"select_all", "Ctrl+A"},
				{"copy", "Ctrl+C"}, {"paste", "Ctrl+V"}, {"paste_style", "Ctrl+Shift+V"}, {"duplicate", "Ctrl+D"}, {"delete", "Del"}, {"marker", "M"}, {"fit_to_beat", "B"}, {"show_all", "0"}, {"frame_by_frame", "Left / Right"},
				{"jump_keyframes", "Up / Down"}, {"loop", "L"}, {"guides", "G"}, {"full_picture", "F"}, {"toggle_chat", "C"}, {"write", "Enter"}};

		for (String[] entry : keys) {
			menu.action(null, text(entry[0]), entry[1], overlay::close);
		}

		overlay.open(menu);
	}

	private static String age(long millis) {
		long minutes = (System.currentTimeMillis() - millis) / MINUTE;

		if (minutes < 1) {
			return text("just_now").getString();
		}

		return minutes < 60 ? minutes + " min" : minutes < 60 * 24 ? minutes / 60 + " h" : minutes / 60 / 24 + " d";
	}

	private void open(Path path) {
		defaultHandleClickEvent(new ClickEvent.OpenFile(path), minecraft, this);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		strips.wakeUp();
		Menu menu = overlay.menu();

		if (menu != null) {
			overlay.close();

			if (!menu.contains(event.x(), event.y()) || menu.click(event.y())) {
				return true;
			}

			overlay.open(menu);
			return true;
		}

		if (event.button() == RIGHT_BUTTON) {
			if (viewport.isMouseOver(event.x(), event.y()) && !Studio.get().isFilming()) {
				startLooking();
			} else if (timeline.isMouseOver(event.x(), event.y())) {
				timeline.openMenu(event);
			}

			return true;
		}

		if (event.button() != LEFT_BUTTON) {
			return false;
		}

		if (!onlyPicture && Math.abs(event.y() - viewport.getBottom()) <= GRIP) {
			resizing = true;
			return true;
		}

		if (!onlyPicture && inspector.click(event.x(), event.y())) {
			setFocused(null);
			return true;
		}

		boolean handled = super.mouseClicked(event, doubleClick);

		if (getFocused() != message && !(getFocused() instanceof NumberField) && !(getFocused() instanceof TextField)) {
			pressed = getFocused();
			setFocused(null);
		}

		if (getFocused() != null) {
			held.clear();
		}

		return handled;
	}

	private void startLooking() {
		looking = true;
		setFocused(null);
		editor.startFlying();
		mouse.lock();
	}

	private void stopLooking() {
		looking = false;
		mouse.unlock();
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
		strips.wakeUp();

		if (resizing) {
			int used = height - timelineSize() - viewport.getBottom();
			timelineHeight = (int) Math.clamp(height - used - event.y(), Timeline.LOWEST, Math.max(Timeline.LOWEST, height * LARGEST_TIMELINE));
			return true;
		}

		if (looking) {
			int scale = minecraft.getWindow().getGuiScale();
			editor.camera().turn(deltaX * scale, deltaY * scale);
			return true;
		}

		return pressed != null ? pressed.mouseDragged(event, deltaX, deltaY) : super.mouseDragged(event, deltaX, deltaY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		strips.wakeUp();
		resizing = false;

		if (event.button() == RIGHT_BUTTON) {
			stopLooking();
			return true;
		}

		if (pressed != null && event.button() == LEFT_BUTTON) {
			GuiEventListener released = pressed;
			pressed = null;
			return released.mouseReleased(event);
		}

		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		strips.wakeUp();

		if (overlay.menu() != null) {
			overlay.menu().scroll(scrollY);
			return true;
		}

		if (looking || viewport.isMouseOver(mouseX, mouseY)) {
			editor.camera().changeSpeed(scrollY);
			return true;
		}

		if (!onlyPicture && inspector.canScroll() && mouseX < viewport.getX() && mouseY > HEADER && mouseY < viewport.getBottom()) {
			inspector.scroll(scrollY);
			return true;
		}

		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		strips.wakeUp();

		if (event.isEscape() && (overlay.menu() != null || getFocused() != null)) {
			overlay.close();
			setFocused(null);
			return true;
		}

		if (event.isEscape() && onlyPicture) {
			onlyPicture = false;
			return true;
		}

		if (getFocused() instanceof TextField) {
			if (!getFocused().keyPressed(event)) {
				setFocused(null);
			}

			return true;
		}

		if (getFocused() == message || getFocused() instanceof NumberField field && (field.isTyping() || event.isLeft() || event.isRight())) {
			return getFocused().keyPressed(event);
		}

		return event.isEscape() ? super.keyPressed(event) : hold(event) || useShortcut(event);
	}

	private boolean useShortcut(KeyEvent event) {
		boolean filming = Studio.get().isFilming();

		if (event.hasControlDownWithQuirk()) {
			if (event.key() == UNDO && !event.hasShiftDown()) {
				editor.workspace().undo();
			} else if (event.key() == REDO || event.key() == UNDO) {
				editor.workspace().redo();
			} else if (event.key() == ALL) {
				editor.selectAll();
			} else if (event.key() == COPY) {
				editor.copy();
			} else if (event.key() == PASTE && !filming) {
				if (event.hasShiftDown()) {
					editor.pasteStyle();
				} else {
					editor.paste();
				}
			} else if (event.key() == DUPLICATE && !filming) {
				editor.duplicate();
			} else {
				return false;
			}

			return true;
		}

		if (event.key() == LEFT || event.key() == RIGHT) {
			int frames = event.hasShiftDown() ? editor.project().size().fps() : 1;
			editor.step(event.key() == LEFT ? -frames : frames);
			return true;
		}

		if (event.key() == WRITE) {
			chatHidden = false;
			onlyPicture = false;
			held.clear();
			setFocused(message);
			return true;
		}

		Runnable action = shortcuts.get(event.key());

		if (action != null && !filming) {
			action.run();
		}

		return action != null;
	}

	/** Keys that fly the camera. Going up and down only works while looking, because the keys do something else otherwise. */
	private boolean hold(KeyEvent event) {
		if (event.hasControlDownWithQuirk() && !looking) {
			return false;
		}

		Options options = minecraft.options;

		for (KeyMapping mapping : new KeyMapping[] {options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keySprint,
				options.keyInventory, options.keyDrop}) {
			if (mapping.matches(event)) {
				held.add(mapping);
				return true;
			}
		}

		for (KeyMapping mapping : new KeyMapping[] {options.keyJump, options.keyShift}) {
			if (looking && mapping.matches(event)) {
				held.add(mapping);
				return true;
			}
		}

		return false;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		held.removeIf(mapping -> mapping.matches(event));
		return super.keyReleased(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private void sendOrStop() {
		if (editor.ai().current().isBusy()) {
			editor.ai().current().stop();
			stopFilming();
		} else {
			sendMessage();
		}
	}

	private void sendMessage() {
		String text = message.value().strip();

		if (!text.isEmpty() && !editor.ai().current().isBusy()) {
			message.clear();
			send(text);
		}
	}

	private void send(String text) {
		editor.pause();
		chat.scrollDown();
		editor.ai().current().send(text);
	}

	private void stopFilming() {
		Studio.get().cancel("The player stopped it.");
	}

	private static Component text(String key) {
		return Component.translatable("onetake.editor." + key);
	}

	/** The numbers of keys differ between Minecraft versions, their names don't. */
	private static int key(String name) {
		return InputConstants.getKey(name).getValue();
	}
}
