package io.github.wrrfsub.onetake.project;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;

/**
 * A video in the making: shots in the order they are shown, and the music under them.
 *
 * @param music file in the media folder, or null
 * @param musicStart where in the music the video starts, in seconds
 * @param musicVolume 1 is as loud as the file
 * @param name what the player calls it, or null
 * @param markers places the player wants to find again, in seconds
 */
public record Project(List<Shot> shots, String music, double musicStart, Double musicVolume, double fadeIn, double fadeOut, VideoSize size,
		String name, List<Double> markers) {
	public static final Project EMPTY = new Project(List.of(), null, 0, 1.0, 0, 1, VideoSize.FULL_HD, null, List.of());
	public static final int MAX_SHOTS = 60;
	public static final int MAX_MARKERS = 100;
	public static final double LOUDEST = 2;
	private static final double SAME_PLACE = 0.05;

	/** @param second how far into the shot */
	public record Moment(int index, Shot shot, double second) {
	}

	public Project {
		shots = List.copyOf(shots);
		markers = markers == null ? List.of() : markers.stream().sorted().distinct().toList();
		musicVolume = musicVolume == null ? 1.0 : musicVolume;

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

	public Project withoutShots(Collection<Integer> removed) {
		return withShots(IntStream.range(0, shots.size()).filter(i -> !removed.contains(i)).mapToObj(shots::get).toList());
	}

	/**
	 * Moves several shots at once. They stay in their order.
	 *
	 * @param place the shot they are put in front of, before anything has moved
	 */
	public Project withMoved(Collection<Integer> moved, int place) {
		List<Shot> before = new ArrayList<>();
		List<Shot> middle = new ArrayList<>();
		List<Shot> after = new ArrayList<>();

		for (int i = 0; i < shots.size(); i++) {
			(moved.contains(i) ? middle : i < place ? before : after).add(shots.get(i));
		}

		before.addAll(middle);
		before.addAll(after);
		return withShots(before);
	}

	/**
	 * Makes every shot as long as a whole number of beats, and starts the music on one, so that all cuts are on the beat.
	 *
	 * @param beat how long one lasts, in seconds
	 * @param first when the first one is heard in the music
	 */
	public Project onBeat(double beat, double first) {
		double start = first + Math.max(0, Math.round((musicStart - first) / beat)) * beat;
		return withMusic(music, start).withShots(shots.stream().map(shot -> shot.lasting(nearestBeats(shot.seconds(), beat) * beat)).toList());
	}

	private static long nearestBeats(double seconds, double beat) {
		long fewest = (long) Math.ceil(Shot.MIN_SECONDS / beat - 1.0E-9);
		long most = (long) Math.floor(Shot.MAX_SECONDS / beat);
		return Math.clamp(Math.round(seconds / beat), Math.max(1, fewest), most);
	}

	/** Sets a marker, or removes the one that is already there. */
	public Project withMarkerToggled(double second) {
		List<Double> changed = new ArrayList<>(markers);

		if (!changed.removeIf(marker -> Math.abs(marker - second) < SAME_PLACE) && changed.size() < MAX_MARKERS) {
			changed.add(second);
		}

		return withMarkers(changed);
	}

	public Project withShots(List<Shot> shots) {
		return new Project(shots, music, musicStart, musicVolume, fadeIn, fadeOut, size, name, markers);
	}

	public Project withMusic(String music, double musicStart) {
		return new Project(shots, music, musicStart, musicVolume, fadeIn, fadeOut, size, name, markers);
	}

	public Project withFades(double fadeIn, double fadeOut) {
		return new Project(shots, music, musicStart, musicVolume, fadeIn, fadeOut, size, name, markers);
	}

	public Project withSize(VideoSize size) {
		return new Project(shots, music, musicStart, musicVolume, fadeIn, fadeOut, size, name, markers);
	}

	public Project withMusicVolume(double volume) {
		return new Project(shots, music, musicStart, volume, fadeIn, fadeOut, size, name, markers);
	}

	public Project withName(String name) {
		return new Project(shots, music, musicStart, musicVolume, fadeIn, fadeOut, size, name, markers);
	}

	public Project withMarkers(List<Double> markers) {
		return new Project(shots, music, musicStart, musicVolume, fadeIn, fadeOut, size, name, markers);
	}
}
