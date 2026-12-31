package io.github.wrrfsub.onetake.editor;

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

	private record Point(double x, double y) {
	}

	private final Editor editor;
	private final WorldPicture picture;
	private final CardPicture card;
	private boolean guides;
	private int margin;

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
		picture.draw(graphics, frame);

		if (!filming) {
			editor.now().ifPresent(now -> drawEffects(graphics, frame, now));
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
			editor.now().ifPresent(now -> drawPath(graphics, frame, now.shot()));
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
		Text.Style style = now.shot().effects().text().style();
		boolean playing = editor.isPlaying();
		card.draw(graphics, frame, playing ? style.opacityAt(now.second(), seconds) : 1, playing ? style.scaleAt(now.second()) : 1);

		if (!editor.isFlying()) {
			Fade in = editor.project().fadeInOf(now.index());
			Fade out = editor.project().fadeOutOf(now.index());
			veil(graphics, frame, in, 1 - now.second() / in.seconds());
			veil(graphics, frame, out, 1 - (seconds - now.second()) / out.seconds());
		}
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
		Vec3 forward = pose.direction();
		double yaw = Math.toRadians(pose.yaw());
		double roll = Math.toRadians(pose.roll());
		Vec3 level = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		Vec3 upright = level.cross(forward);
		Vec3 right = level.scale(Math.cos(roll)).subtract(upright.scale(Math.sin(roll)));
		Vec3 up = upright.scale(Math.cos(roll)).add(level.scale(Math.sin(roll)));
		double depth = offset.dot(forward);

		if (depth < NEAR) {
			return null;
		}

		double scale = frame.height() / 2.0 / Math.tan(Math.toRadians(pose.fov()) / 2) / depth;
		return new Point(
				frame.x() + frame.width() / 2.0 + offset.dot(right) * scale,
				frame.y() + frame.height() / 2.0 - offset.dot(up) * scale);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		return isMouseOver(event.x(), event.y());
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
