package io.github.wrrfsub.onetake.project;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * A video in the making: shots in the order they are shown, and the music under them.
 *
 * @param music file in the media folder, or null
 * @param musicStart where in the music the video starts, in seconds
 */
public record Project(List<Shot> shots, String music, double musicStart, double fadeIn, double fadeOut, VideoSize size) {
	public static final Project EMPTY = new Project(List.of(), null, 0, 0, 1, VideoSize.FULL_HD);
	public static final int MAX_SHOTS = 60;

	/** @param second how far into the shot */
	public record Moment(int index, Shot shot, double second) {
	}

	public Project {
		shots = List.copyOf(shots);

		if (size == null || shots.stream().map(Shot::name).distinct().count() != shots.size()) {
			throw new IllegalArgumentException("Impossible project");
		}
	}

	public double seconds() {
		return startOf(shots.size());
	}

	/** When a shot starts, in seconds. */
	public double startOf(int index) {
		return shots.stream().limit(index).mapToDouble(Shot::seconds).sum();
	}

	/** What is shown at the given second, or the end of the last shot if the video is shorter. */
	public Optional<Moment> at(double second) {
		double start = 0;

		for (int i = 0; i < shots.size(); i++) {
			Shot shot = shots.get(i);

			if (second < start + shot.seconds() || i == shots.size() - 1) {
				return Optional.of(new Moment(i, shot, Math.clamp(second - start, 0, shot.seconds())));
			}

			start += shot.seconds();
		}

		return Optional.empty();
	}

	/** How the picture of a shot starts. */
	public Fade fadeInOf(int index) {
		Fade fade = index == 0 ? new Fade(fadeIn, 0) : shots.get(index).effects().transition().fadeAfter();
		return fade.atMost(shots.get(index).seconds() / 2);
	}

	/** How the picture of a shot ends. */
	public Fade fadeOutOf(int index) {
		Fade fade = index == shots.size() - 1 ? new Fade(fadeOut, 0) : shots.get(index + 1).effects().transition().fadeBefore();
		return fade.atMost(shots.get(index).seconds() / 2);
	}

	public Optional<Shot> shot(String name) {
		return shots.stream().filter(shot -> shot.name().equals(name)).findFirst();
	}

	public int indexOf(String name) {
		return shots.stream().map(Shot::name).toList().indexOf(name);
	}

	public String freeName() {
		int number = shots.size() + 1;

		while (indexOf("shot-" + number) >= 0) {
			number++;
		}

		return "shot-" + number;
	}

	/** Replaces the shot with the same name, or adds the shot at the end. */
	public Project with(Shot shot) {
		int index = indexOf(shot.name());
		return index < 0 ? withShotAt(shots.size(), shot) : withShot(index, old -> shot);
	}

	public Project withShot(int index, UnaryOperator<Shot> change) {
		List<Shot> changed = new ArrayList<>(shots);
		changed.set(index, change.apply(shots.get(index)));
		return withShots(changed);
	}

	/** Puts a shot at a place on the timeline. If it already is on it, it moves. */
	public Project withShotAt(int index, Shot shot) {
		List<Shot> changed = new ArrayList<>(shots);
		changed.removeIf(other -> other.name().equals(shot.name()));
		changed.add(Math.clamp(index, 0, changed.size()), shot);
		return withShots(changed);
	}

	public Project withoutShot(int index) {
		List<Shot> changed = new ArrayList<>(shots);
		changed.remove(index);
		return withShots(changed);
	}

	public Project withShots(List<Shot> shots) {
		return new Project(shots, music, musicStart, fadeIn, fadeOut, size);
	}

	public Project withMusic(String music, double musicStart) {
		return new Project(shots, music, musicStart, fadeIn, fadeOut, size);
	}

	public Project withFades(double fadeIn, double fadeOut) {
		return new Project(shots, music, musicStart, fadeIn, fadeOut, size);
	}

	public Project withSize(VideoSize size) {
		return new Project(shots, music, musicStart, fadeIn, fadeOut, size);
	}
}
