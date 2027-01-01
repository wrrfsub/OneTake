package io.github.wrrfsub.onetake.editor;

import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.project.Fade;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.ShotCamera;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.studio.Studio;

/** The live picture, with the path of the camera drawn into it. */
final class Viewport extends AbstractWidget {
	private static final int PATH_DOTS = 80;
	private static final double NEAR = 0.3;
	private static final int REACH = 13;
	private static final double APP_TOP = 0.12;
	private static final double APP_BOTTOM = 0.2;
	private static final double APP_RIGHT = 0.14;

	private record Point(double x, double y) {
	}

	private final Editor editor;
	private final WorldPicture picture;
	private final CardPicture card;
	private boolean guides;
	private int margin;
	/** The keyframe that is moved with the mouse, or -1. */
	private int movedKey = -1;

	Viewport(Editor editor, WorldPicture picture, CardPicture card) {
		super(0, 0, 0, 0, Component.translatable("onetake.editor.viewport"));
		this.editor = editor;
		this.picture = picture;
		this.card = card;
	}

	void toggleGuides() {
		guides = !guides;
	}

	boolean hasGuides() {
		return guides;
	}

	/** @param margin the space around the picture */
	void setMargin(int margin) {
		this.margin = margin;
	}

	/** Where the picture is, without the bars next to it. */
	Area frame() {
		boolean filming = Studio.get().isFilming() && picture.aspect() > 0;
		return new Area(getX(), getY(), width, height).inset(margin).fit(filming ? picture.aspect() : editor.project().size().aspect());
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Area frame = frame();
		boolean filming = Studio.get().isFilming();
		graphics.fill(getX(), getY(), getRight(), getBottom(), Theme.BACKGROUND);
		Project.Moment now = filming ? null : editor.now().orElse(null);
		picture.draw(graphics, frame, now == null || editor.isFlying() ? 1 : zoomAt(now));

		if (now != null) {
			if (editor.isPlaying()) {
				picture.drawBefore(graphics, frame, now.index(), now.shot().effects().transition().before(now.second()));
			}

			drawEffects(graphics, frame, now);
		}

		if (guides) {
			drawGuides(graphics, frame);
		}

		if (filming) {
			drawProgress(graphics, frame);
			return;
		}

		if (editor.isFlying()) {
			graphics.enableScissor(frame.x(), frame.y(), frame.right(), frame.bottom());
			editor.now().ifPresent(shown -> drawPath(graphics, frame, shown.shot()));
			graphics.disableScissor();
		}

		if (editor.project().shots().isEmpty()) {
			String hint = Component.translatable("onetake.editor.start_hint").getString();
			int hintWidth = Type.TEXT.width(hint) + 28;
			int left = frame.x() + (frame.width() - hintWidth) / 2;
			Paint.rounded(graphics, left, frame.bottom() - 52, hintWidth, 34, 17, 0xD0141418);
			Paint.text(graphics, Type.TEXT, hint, left + 14, frame.bottom() - 35, Theme.TEXT);
		}
	}

	/** What is added when the video is cut. While nothing plays, titles stay visible, so that the player can change them. */
	private void drawEffects(GuiGraphicsExtractor graphics, Area frame, Project.Moment now) {
		double seconds = now.shot().seconds();
		Text text = now.shot().effects().text();
		boolean playing = editor.isPlaying();
		card.draw(graphics, frame, playing ? text.opacityAt(now.second(), seconds) : 1, playing ? text.scaleAt(now.second(), seconds) : 1);

		if (!editor.isFlying()) {
			Fade in = editor.project().fadeInOf(now.index());
			Fade out = editor.project().fadeOutOf(now.index());
			veil(graphics, frame, in, 1 - now.second() / in.seconds());
			veil(graphics, frame, out, 1 - (seconds - now.second()) / out.seconds());
		}
	}

	private double zoomAt(Project.Moment now) {
		List<Shot> shots = editor.project().shots();
		double before = now.index() == 0 ? 1 : now.shot().effects().transition().zoom(now.second());
		double after = now.index() == shots.size() - 1 ? 1
				: shots.get(now.index() + 1).effects().transition().zoom(now.shot().seconds() - now.second());
		return Math.max(before, after);
	}

	private static void veil(GuiGraphicsExtractor graphics, Area frame, Fade fade, double amount) {
		if (fade.seconds() > 0 && amount > 0) {
			graphics.fill(frame.x(), frame.y(), frame.right(), frame.bottom(), Paint.faded(0xFF000000 | fade.color(), amount));
		}
	}

	private static void drawGuides(GuiGraphicsExtractor graphics, Area frame) {
		for (int i = 1; i < 3; i++) {
			int x = frame.x() + frame.width() * i / 3;
			int y = frame.y() + frame.height() * i / 3;
			graphics.fill(x, frame.y(), x + 1, frame.bottom(), 0x60FFFFFF);
			graphics.fill(frame.x(), y, frame.right(), y + 1, 0x60FFFFFF);
		}

		if (frame.height() > frame.width()) {
			drawAppButtons(graphics, frame);
		}
	}

	/** Where apps for short videos put their buttons and texts, so nothing important should be there. */
	private static void drawAppButtons(GuiGraphicsExtractor graphics, Area frame) {
		int top = frame.y() + (int) (frame.height() * APP_TOP);
		int bottom = frame.bottom() - (int) (frame.height() * APP_BOTTOM);
		graphics.fill(frame.x(), frame.y(), frame.right(), top, 0x38FF3B30);
		graphics.fill(frame.x(), bottom, frame.right(), frame.bottom(), 0x38FF3B30);
		graphics.fill(frame.right() - (int) (frame.width() * APP_RIGHT), frame.y() + frame.height() / 2, frame.right(), bottom, 0x38FF3B30);
	}

	private void drawProgress(GuiGraphicsExtractor graphics, Area frame) {
		Studio.Progress progress = Studio.get().progress();
		double done = progress.total() == 0 ? 0 : (double) progress.filmed() / progress.total();
		String label = Component.translatable("onetake.editor.filming", Math.round(done * 100)).getString();
		int labelWidth = Type.STRONG.width(label) + 34;
		Paint.rounded(graphics, frame.x() + 12, frame.y() + 12, labelWidth, 28, 14, 0xD0141418);
		Paint.dot(graphics, frame.x() + 23, frame.y() + 26, 8, Theme.ACCENT);
		Paint.text(graphics, Type.STRONG, label, frame.x() + 37, frame.y() + 26, Theme.TEXT);
		graphics.fill(frame.x(), frame.bottom() - 3, frame.right(), frame.bottom(), 0x80141418);
		graphics.fill(frame.x(), frame.bottom() - 3, frame.x() + (int) (frame.width() * done), frame.bottom(), Theme.ACCENT);
	}

	private void drawPath(GuiGraphicsExtractor graphics, Area frame, Shot shot) {
		CameraPose pose = editor.pose();
		ShotCamera camera = editor.cameraOf(shot);

		for (int i = 0; i <= PATH_DOTS; i++) {
			Point point = project(pose, frame, camera.steadyPoseAt(shot.seconds() * i / PATH_DOTS).position());

			if (point != null) {
				Paint.dot(graphics, (int) point.x() - 1, (int) point.y(), 3, 0xD0F1EEE8);
			}
		}

		for (int i = 0; i < shot.keys().size(); i++) {
			Key key = shot.keys().get(i);
			Point point = project(pose, frame, key.view().position());

			if (point != null) {
				int x = (int) point.x();
				int y = (int) point.y();
				Paint.dot(graphics, x - 11, y, 22, 0xD0141418);
				Paint.dot(graphics, x - 9, y, 18, i == editor.selectedKey() ? Theme.ACCENT : Theme.TEXT);
				Paint.centered(graphics, Type.SMALL, String.valueOf(i + 1), x + 1, y, i == editor.selectedKey() ? Theme.TEXT : Theme.BACKGROUND);
			}
		}
	}

	/** @return where a place in the world is in the picture, or null if it's behind the camera */
	private static Point project(CameraPose pose, Area frame, Vec3 place) {
		Vec3 offset = place.subtract(pose.position());
		double depth = offset.dot(pose.direction());

		if (depth < NEAR) {
			return null;
		}

		double scale = pixelsPerBlock(pose, frame, depth);
		return new Point(
				frame.x() + frame.width() / 2.0 + offset.dot(pose.right()) * scale,
				frame.y() + frame.height() / 2.0 - offset.dot(pose.up()) * scale);
	}

	private static double pixelsPerBlock(CameraPose pose, Area frame, double depth) {
		return frame.height() / 2.0 / Math.tan(Math.toRadians(pose.fov()) / 2) / depth;
	}

	/** @return the keyframe whose number is at this place in the picture, or -1 */
	private int keyAt(double x, double y) {
		Project.Moment now = editor.now().orElse(null);

		if (!editor.isFlying() || now == null || Studio.get().isFilming()) {
			return -1;
		}

		for (int i = now.shot().keys().size() - 1; i >= 0; i--) {
			Point point = project(editor.pose(), frame(), now.shot().keys().get(i).view().position());

			if (point != null && Math.hypot(point.x() - x, point.y() - y) < REACH) {
				return i;
			}
		}

		return -1;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		movedKey = keyAt(event.x(), event.y());

		if (movedKey >= 0) {
			int shot = editor.now().orElseThrow().index();

			if (doubleClick) {
				editor.selectKey(shot, movedKey);
				movedKey = -1;
			} else {
				editor.pickKey(shot, movedKey);
			}
		}
	}

	/** Moves a keyframe to the side and up, as far away from the camera as it was. It keeps looking at the same place. */
	@Override
	protected void onDrag(MouseButtonEvent event, double deltaX, double deltaY) {
		Project.Moment now = editor.now().orElse(null);

		if (movedKey < 0 || now == null || movedKey >= now.shot().keys().size()) {
			return;
		}

		CameraPose pose = editor.pose();
		double depth = Math.max(NEAR, now.shot().keys().get(movedKey).view().position().subtract(pose.position()).dot(pose.direction()));
		double blocks = 1 / pixelsPerBlock(pose, frame(), depth);
		Vec3 way = pose.right().scale(deltaX * blocks).subtract(pose.up().scale(deltaY * blocks));
		int key = movedKey;
		editor.dragShot(now.index(), shot -> shot.withView(key, shot.keys().get(key).view().movedBy(way)));
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		if (movedKey >= 0) {
			movedKey = -1;
			editor.workspace().finishDrag();
		}
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
