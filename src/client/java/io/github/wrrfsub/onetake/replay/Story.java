package io.github.wrrfsub.onetake.replay;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import com.google.gson.JsonElement;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.acting.Moment;
import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.project.Follow;

/** Tells in words what happens in a replay, for AIs that look for the best moments. */
public final class Story {
	private static final int MOST_ROWS = 32;
	private static final int MOST_EVENTS = 70;
	private static final double SHORTEST_STEP = 0.5;
	private static final double HALF_WINDOW = 0.25;
	private static final double SAME_EVENT_SECONDS = 3;

	private final Replay replay;
	private final double from;
	private final double to;

	public Story(Replay replay, double from, double to) {
		this.replay = replay;
		this.from = from;
		this.to = to;
	}

	/** Where somebody is and what they do. */
	public String way(String who, Track track) {
		boolean isRecorder = who.equals(Follow.PLAYER) || who.equals(replay.info().playerName());
		double step = Math.max(SHORTEST_STEP, (to - from) / MOST_ROWS);
		StringJoiner lines = new StringJoiner("\n");

		for (double second = from; second <= to; second += step) {
			Vec3 position = track.positionAt(second);
			Vec3 moved = track.positionAt(second + HALF_WINDOW).subtract(track.positionAt(second - HALF_WINDOW)).scale(0.5 / HALF_WINDOW);
			lines.add(String.format(Locale.ROOT, "%6.1f s  [%.1f, %.1f, %.1f]  %s", second, position.x, position.y, position.z,
					doing(moved, isRecorder ? replay.player().at(second) : null, track.headingAt(second))));
		}

		return lines.toString();
	}

	private String doing(Vec3 moved, Moment moment, float heading) {
		double speed = moved.horizontalDistance();
		List<String> words = new ArrayList<>();

		if (moment != null && moment.gliding()) {
			words.add("glides");
		} else if (moved.y < -8) {
			words.add("falls");
		} else if (moved.y > 3) {
			words.add("goes up");
		} else {
			words.add(speed < 0.4 ? "stands" : speed < 2 ? "goes slowly" : speed < 5 ? "walks" : speed < 8 ? "sprints" : speed < 60 ? "moves fast" : "teleports");
		}

		if (speed >= 0.4) {
			words.add(String.format(Locale.ROOT, "%.0f blocks/s %s", speed, direction(heading)));
		}

		if (moment != null) {
			switch (moment.pose()) {
				case CROUCHING -> words.add("sneaks");
				case SWIMMING -> words.add("swims");
				case SLEEPING -> words.add("sleeps");
				default -> {
				}
			}

			if (moment.swing() > 0) {
				words.add("swings the arm");
			}

			String held = held(moment);

			if (held != null) {
				words.add((moment.using() > 0 ? "uses " : "holds ") + held);
			}
		}

		return String.join(", ", words);
	}

	private String held(Moment moment) {
		JsonElement item = replay.player().outfits().get(moment.outfit()).get(EquipmentSlot.MAINHAND);
		return item == null || !item.isJsonObject() || !item.getAsJsonObject().has("id") ? null
				: item.getAsJsonObject().get("id").getAsString().replace("minecraft:", "");
	}

	private static String direction(float yaw) {
		String[] names = {"south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast"};
		return names[Math.floorMod(Math.round(yaw / 45), names.length)];
	}

	/** What happened, with things that happen again and again in one line. */
	public String events() {
		List<ReplayEvent> events = new ArrayList<>(replay.info().events().stream()
				.filter(event -> second(event) >= from && second(event) <= to).toList());

		if (events.size() > MOST_EVENTS) {
			events.removeIf(event -> event.type() == ReplayEvent.Type.BLOCKS);
		}

		List<String> lines = new ArrayList<>();

		for (int i = 0; i < events.size(); ) {
			ReplayEvent first = events.get(i);
			ReplayEvent last = first;
			int count = 0;

			while (i < events.size() && events.get(i).type() == first.type() && isSame(first, events.get(i))
					&& second(events.get(i)) - second(last) <= SAME_EVENT_SECONDS) {
				last = events.get(i++);
				count++;
			}

			lines.add(String.format(Locale.ROOT, "%6.1f s  %s%s at [%.0f, %.0f, %.0f]", second(first), first.text(),
					count == 1 ? "" : String.format(Locale.ROOT, " (%d times until %.1f s)", count, second(last)), first.x(), first.y(), first.z()));
		}

		if (lines.size() > MOST_EVENTS) {
			int more = lines.size() - MOST_EVENTS;
			lines = new ArrayList<>(lines.subList(0, MOST_EVENTS));
			lines.add("and " + more + " more. Ask for a shorter part to see them.");
		}

		return lines.isEmpty() ? "none" : String.join("\n", lines);
	}

	private static boolean isSame(ReplayEvent first, ReplayEvent other) {
		return first.type() == ReplayEvent.Type.BLOCKS || first.text().equals(other.text());
	}

	private static double second(ReplayEvent event) {
		return (double) event.tick() / Performance.TICKS_PER_SECOND;
	}
}
