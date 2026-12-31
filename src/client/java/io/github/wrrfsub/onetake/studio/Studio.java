package io.github.wrrfsub.onetake.studio;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.replay.ReplayWorld;

/** Moves the camera of the game. Runs one {@link Shoot} at a time. Everything here happens on the render thread. */
public final class Studio {
	private static final Studio INSTANCE = new Studio();
	private static final long SECOND = 1_000_000_000L;
	private static final long TERRAIN_PATIENCE_NANOS = 10 * SECOND;
	private static final int TERRAIN_SETTLE_FRAMES = 5;
	private static final long WORLD_PATIENCE_NANOS = 2 * SECOND;
	private static final long WORLD_POLL_NANOS = 100_000;

	public record Progress(int filmed, int total) {
	}

	/** @param slowdown how much longer than the shot itself it took to film, 1 or less if the game kept up */
	public record Report(double slowdown, boolean terrainMissing) {
	}

	/** Has the camera while nothing is filmed, and gets to see everything that is. */
	public interface Monitor {
		/** Called before each frame. */
		void beginFrame();

		/** Called after the world has moved on, before it's drawn. */
		void placeCast();

		CameraPose pose();

		boolean showsPlayer();

		/** The size of the picture in pixels while nothing is filmed. */
		int pictureWidth();

		int pictureHeight();

		/** Called with the finished picture of the world, before menus are drawn over it. */
		void show(RenderTarget picture);
	}

	private final FilmClock clock = new FilmClock();
	private volatile Progress progress = new Progress(0, 0);
	private Take take;
	private Monitor monitor;
	private int windowWidth;
	private int windowHeight;

	private Studio() {
	}

	public static Studio get() {
		return INSTANCE;
	}

	public CompletableFuture<Report> film(Shoot shoot) {
		Minecraft minecraft = Minecraft.getInstance();

		if (take != null) {
			return CompletableFuture.failedFuture(new ShootException("Already filming. Wait until it's done."));
		}

		if (minecraft.level == null || minecraft.player == null) {
			return CompletableFuture.failedFuture(new ShootException("Nobody is in a world. Join one first."));
		}

		Screen screen = minecraft.gui.screen();

		if (screen != null && monitor == null && !(screen instanceof PauseScreen)) {
			return CompletableFuture.failedFuture(new ShootException("The player has a menu open. Ask them to close it."));
		}

		take = new Take(shoot, new Stage(minecraft, shoot, monitor != null));
		progress = new Progress(0, shoot.capturedFrames());
		clock.start();
		return take.done;
	}

	public void cancel(String reason) {
		if (take != null) {
			finish(new ShootException(reason));
		}
	}

	/** @param monitor or null to give the camera back to the player */
	public void setMonitor(Monitor monitor) {
		this.monitor = monitor;
	}

	public boolean hasMonitor() {
		return monitor != null;
	}

	public boolean hasCamera() {
		return take != null || monitor != null;
	}

	public boolean isFilming() {
		return take != null;
	}

	/** The size of what is being filmed. */
	public int filmWidth() {
		return take.shoot.width();
	}

	public int filmHeight() {
		return take.shoot.height();
	}

	/** Frames per second the game may render at most, so it doesn't run ahead of servers that can't follow the film clock. */
	public int framerateLimit() {
		return Minecraft.getInstance().hasSingleplayerServer() || ReplayWorld.current().isPresent() ? Options.UNLIMITED_FRAMERATE_CUTOFF : take.shoot.fps();
	}

	public Progress progress() {
		return progress;
	}

	public Optional<CameraPose> pose() {
		if (take != null) {
			return Optional.of(take.frame().pose());
		}

		return Optional.ofNullable(monitor).map(Monitor::pose);
	}

	public boolean showsPlayer() {
		return ReplayWorld.current().isEmpty() && (take != null ? take.shoot.showPlayer() : monitor != null && monitor.showsPlayer());
	}

	public void beginFrame() {
		if (take != null) {
			prepareTake();
		}

		if (monitor != null) {
			monitor.beginFrame();
		}
	}

	/** Makes the game believe that the window has the size of the picture, until {@link #endWorld}. */
	public void beginWorld() {
		ReplayWorld.current().ifPresent(replay -> {
			pose().ifPresent(pose -> replay.follow(pose.position()));
			replay.showPlayer();
		});

		if (!hasCamera()) {
			return;
		}

		if (take != null) {
			take.stage.placeCast(take.frame());
		} else {
			monitor.placeCast();
		}

		Window window = Minecraft.getInstance().getWindow();
		windowWidth = window.getWidth();
		windowHeight = window.getHeight();
		window.setWidth(take != null ? take.shoot.width() : monitor.pictureWidth());
		window.setHeight(take != null ? take.shoot.height() : monitor.pictureHeight());
	}

	public void endWorld() {
		if (windowWidth > 0) {
			Window window = Minecraft.getInstance().getWindow();
			window.setWidth(windowWidth);
			window.setHeight(windowHeight);
			windowWidth = 0;
		}
	}

	public void endFrame(RenderTarget picture) {
		if (take != null && !take.allFilmed()) {
			filmFrame(picture);
		}

		if (monitor != null) {
			monitor.show(picture);
		}
	}

	private void prepareTake() {
		Minecraft minecraft = Minecraft.getInstance();

		if (minecraft.level == null || minecraft.player == null) {
			cancel("The world was closed while filming.");
		} else if (minecraft.gui.screen() != null && monitor == null) {
			cancel("Filming stopped because a menu was opened in the game.");
		} else {
			boolean worldIsLoading = take.missingChunks > 0;

			if (!take.holding || worldIsLoading) {
				clock.advance(take.holding ? SECOND / take.shoot.fps() : Math.round(take.frame().step() * SECOND));
				waitForWorld(minecraft);
			}

			take.stage.prepare(take.frame());
		}
	}

	private void filmFrame(RenderTarget picture) {
		take.holding = take.frame().captured() && take.waitsForTerrain();

		if (take.holding) {
			return;
		}

		if (take.frame().captured()) {
			Take filmed = take;
			Screenshot.takeScreenshot(picture, image -> deliver(filmed, image));
		}

		take.index++;
	}

	/**
	 * Rendering can be faster than an integrated server, and creatures would jump if it fell behind. A world that stands
	 * still for too long is left behind for the rest of the take.
	 */
	private void waitForWorld(Minecraft minecraft) {
		MinecraftServer server = minecraft.getSingleplayerServer();
		long start = System.nanoTime();

		while (server != null && !take.worldStandsStill
				&& Util.getNanos() - server.getNextTickTime() > SECOND / SharedConstants.TICKS_PER_SECOND) {
			LockSupport.parkNanos(WORLD_POLL_NANOS);
			take.worldStandsStill = System.nanoTime() - start > WORLD_PATIENCE_NANOS;
		}
	}

	private void deliver(Take filmed, NativeImage image) {
		if (take != filmed) {
			image.close();
			return;
		}

		try {
			take.shoot.sink().accept(image);
		} catch (Exception e) {
			finishLater(e);
			return;
		}

		progress = new Progress(progress.filmed() + 1, progress.total());

		if (progress.filmed() == progress.total()) {
			finishLater(null);
		}
	}

	/** Pictures arrive while the game draws, and going back in a replay would exchange the world it's drawing. */
	private void finishLater(Exception failure) {
		Take finished = take;
		Minecraft.getInstance().schedule(() -> {
			if (take == finished) {
				finish(failure);
			}
		});
	}

	private void finish(Exception failure) {
		Take finished = take;
		take = null;
		clock.stop();
		finished.stage.close();

		if (failure == null) {
			finished.done.complete(finished.report());
		} else {
			finished.done.completeExceptionally(failure);
		}
	}

	private static final class Take {
		private final Shoot shoot;
		private final Stage stage;
		private final CompletableFuture<Report> done = new CompletableFuture<>();
		private int index;
		private boolean holding;
		private boolean worldStandsStill;
		private int missingChunks;
		private int settledFrames;
		private final long started;
		private long lastCheck;
		private long lastProgress;
		private long waited;
		private boolean gaveUp;

		private Take(Shoot shoot, Stage stage) {
			this.shoot = shoot;
			this.stage = stage;
			this.started = System.nanoTime();
		}

		private Frame frame() {
			return shoot.frames().get(Math.min(index, shoot.frames().size() - 1));
		}

		private boolean allFilmed() {
			return index >= shoot.frames().size();
		}

		private Report report() {
			double seconds = (double) (System.nanoTime() - started - waited) / SECOND;
			return new Report(seconds * shoot.fps() / shoot.frames().size(), gaveUp);
		}

		/** Waits as long as new chunks keep coming, and only once if they stop coming before all are there. */
		private boolean waitsForTerrain() {
			Minecraft minecraft = Minecraft.getInstance();
			long now = System.nanoTime();
			int missingBefore = missingChunks;
			missingChunks = Terrain.missingChunks(minecraft);

			if (holding) {
				waited += now - lastCheck;
			}

			if (!holding || missingChunks < missingBefore) {
				lastProgress = now;
			}

			lastCheck = now;
			gaveUp |= now - lastProgress > TERRAIN_PATIENCE_NANOS;
			settledFrames = missingChunks == 0 && Terrain.isBuilt(minecraft) ? settledFrames + 1 : 0;
			return !gaveUp && settledFrames < (holding ? TERRAIN_SETTLE_FRAMES : 1);
		}
	}
}
