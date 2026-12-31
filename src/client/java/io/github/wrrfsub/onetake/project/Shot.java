package io.github.wrrfsub.onetake.project;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

import net.minecraft.util.Mth;

import io.github.wrrfsub.onetake.camera.CameraPath;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.camera.Shake;

/**
 * One camera movement without a cut.
 *
 * @param keys in order, at least one
 * @param time time of day in ticks, or null to keep the time of the world
 * @param timeEnd time of day at the end, or null if it stays the same
 * @param picture file in the media folder that is shown over the shot, or null
 * @param effects null in files from before there were effects
 */
public record Shot(String name, double seconds, List<Key> keys, Easing easing, Double time, Double timeEnd,
		boolean clearWeather, boolean showPlayer, String picture, Effects effects) {
	public static final double MIN_SECONDS = 0.5;
	public static final double MAX_SECONDS = 60;
	public static final int MAX_KEYS = 20;
	public static final double MIN_KEY_DISTANCE = 0.05;

	public Shot {
		keys = List.copyOf(keys);
		effects = effects == null ? Effects.NONE : effects;

		if (keys.isEmpty() || easing == null || seconds < MIN_SECONDS || seconds > MAX_SECONDS) {
			throw new IllegalArgumentException("Impossible shot " + name);
		}

		for (int i = 0; i < keys.size(); i++) {
			double at = keys.get(i).at();

			if (at < 0 || at > seconds || i > 0 && at <= keys.get(i - 1).at()) {
				throw new IllegalArgumentException("Keyframe " + (i + 1) + " of " + name + " is at an impossible time");
			}
		}
	}

	/** Puts keyframes at the times that make the camera move at a steady speed. */
	public static List<Key> steady(List<Keyframe> views, double seconds, Easing easing) {
		double[] times = new CameraPath(views, easing).times();
		List<Key> keys = new ArrayList<>();

		for (int i = 0; i < times.length; i++) {
			double earliest = i == 0 ? 0 : keys.getLast().at() + MIN_KEY_DISTANCE;
			double latest = seconds - (times.length - 1 - i) * MIN_KEY_DISTANCE;
			keys.add(new Key(Math.max(earliest, Math.min(latest, times[i] * seconds)), views.get(i)));
		}

		return keys;
	}

	public CameraPath path() {
		return new CameraPath(keys.stream().map(Key::view).toList(), keys.stream().mapToDouble(key -> key.at() / seconds).toArray(), easing);
	}

	public CameraPose poseAt(double second) {
		return poseAt(path(), second);
	}

	/** @param path the {@link #path} of this shot, for many poses in a row */
	public CameraPose poseAt(CameraPath path, double second) {
		return Shake.apply(path.poseAt(second / seconds), effects.shake(), second);
	}

	public OptionalDouble timeOfDayAt(double second) {
		if (time == null) {
			return OptionalDouble.empty();
		}

		return OptionalDouble.of(timeEnd == null ? time : Mth.lerp(Mth.clamp(second / seconds, 0, 1), time, timeEnd));
	}

	/** Whether a video of the other shot shows the same as one of this shot. */
	public boolean looksLike(Shot other) {
		return filmed().equals(other.filmed());
	}

	/** Without everything that can change after the shot is filmed. */
	private Shot filmed() {
		return named("").withPicture(null).withEffects(effects.filmed());
	}

	public Shot named(String name) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	/** Makes the shot longer or shorter. The keyframes move along. */
	public Shot lasting(double seconds) {
		double length = Mth.clamp(seconds, Math.max(MIN_SECONDS, keys.size() * MIN_KEY_DISTANCE), MAX_SECONDS);
		List<Key> moved = keys.stream().map(key -> new Key(Math.min(length, key.at() * length / this.seconds), key.view())).toList();
		return new Shot(name, length, moved, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	/** Adds time at the end, where the camera stays at the last keyframe. */
	public Shot extended(double seconds) {
		return new Shot(name, Math.min(MAX_SECONDS, this.seconds + seconds), keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	/**
	 * Cuts the shot in two that look like one if they are played after each other.
	 *
	 * @param nameOfSecond how the part after the cut is called
	 */
	public List<Shot> split(double second, String nameOfSecond) {
		if (second < MIN_SECONDS || second > seconds - MIN_SECONDS) {
			throw new IllegalArgumentException("Can't split " + name + " at " + second);
		}

		Keyframe cut = Keyframe.of(path().poseAt(second / seconds));
		List<Key> before = new ArrayList<>(keys.stream().filter(key -> key.at() < second - MIN_KEY_DISTANCE).toList());
		before.add(new Key(second, cut));
		List<Key> after = new ArrayList<>(List.of(new Key(0, cut)));
		keys.stream().filter(key -> key.at() > second + MIN_KEY_DISTANCE).map(key -> new Key(key.at() - second, key.view())).forEach(after::add);
		Double timeAtCut = timeEnd == null ? time : Double.valueOf(timeOfDayAt(second).orElseThrow());

		return List.of(
				new Shot(name, second, before, easing.startsSoftly() ? Easing.IN : Easing.NONE, time, timeEnd == null ? null : timeAtCut,
						clearWeather, showPlayer, picture, effects),
				new Shot(nameOfSecond, seconds - second, after, easing.stopsSoftly() ? Easing.OUT : Easing.NONE, timeAtCut, timeEnd,
						clearWeather, showPlayer, picture, effects.after(second)));
	}

	public Shot withKeys(List<Key> keys) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	/** Adds a keyframe, or replaces the one that is already there. */
	public Shot withKey(Key key) {
		List<Key> changed = new ArrayList<>(keys);
		changed.removeIf(other -> Math.abs(other.at() - key.at()) < MIN_KEY_DISTANCE);
		changed.add(key);
		changed.sort(Comparator.comparingDouble(Key::at));
		return withKeys(changed);
	}

	public Shot withView(int index, Keyframe view) {
		List<Key> changed = new ArrayList<>(keys);
		changed.set(index, new Key(keys.get(index).at(), view));
		return withKeys(changed);
	}

	/** Moves a keyframe to another time, but not past the ones next to it. */
	public Shot withKeyAt(int index, double second) {
		double earliest = index == 0 ? 0 : keys.get(index - 1).at() + MIN_KEY_DISTANCE;
		double latest = index == keys.size() - 1 ? seconds : keys.get(index + 1).at() - MIN_KEY_DISTANCE;
		List<Key> changed = new ArrayList<>(keys);
		changed.set(index, new Key(Math.max(earliest, Math.min(latest, second)), keys.get(index).view()));
		return withKeys(changed);
	}

	public Shot withoutKey(int index) {
		List<Key> changed = new ArrayList<>(keys);
		changed.remove(index);
		return withKeys(changed);
	}

	public Shot withEasing(Easing easing) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	public Shot withTime(Double time, Double timeEnd) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	public Shot withClearWeather(boolean clearWeather) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	public Shot withShowPlayer(boolean showPlayer) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	public Shot withPicture(String picture) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}

	public Shot withEffects(Effects effects) {
		return new Shot(name, seconds, keys, easing, time, timeEnd, clearWeather, showPlayer, picture, effects);
	}
}
