package io.github.wrrfsub.onetake.tool;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.regex.Pattern;

import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.project.VideoSize;
import io.github.wrrfsub.onetake.video.Library;

/** Checks for arguments that come from the AI. */
final class Arguments {
	private static final double MAX_COORDINATE = 29_999_984;
	private static final double MAX_HEIGHT = 4096;
	private static final int MAX_TEXT = 80;
	private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

	private Arguments() {
	}

	static <T> List<T> list(String name, List<T> values, int max) {
		if (values == null || values.isEmpty() || values.size() > max || values.contains(null)) {
			throw new ToolException(name + " needs 1 to " + max + " entries.");
		}

		return values;
	}

	static double number(String name, Double value, double min, double max, double fallback) {
		if (value == null) {
			return fallback;
		}

		return number(name, value, min, max);
	}

	static double number(String name, Double value, double min, double max) {
		if (value == null || !(value >= min && value <= max)) {
			throw new ToolException(String.format(Locale.ROOT, "%s has to be a number from %s to %s.", name, plain(min), plain(max)));
		}

		return value;
	}

	static Vec3 position(String name, List<Double> value) {
		if (value == null || value.size() != 3 || value.stream().anyMatch(Objects::isNull)) {
			throw new ToolException(name + " has to be [x, y, z].");
		}

		return new Vec3(
				number(name + " x", value.get(0), -MAX_COORDINATE, MAX_COORDINATE),
				number(name + " y", value.get(1), -MAX_HEIGHT, MAX_HEIGHT),
				number(name + " z", value.get(2), -MAX_COORDINATE, MAX_COORDINATE));
	}

	static <E extends Enum<E>> E choice(String name, String value, Class<E> type, E fallback) {
		if (value == null) {
			return fallback;
		}

		for (E constant : type.getEnumConstants()) {
			if (constant.name().toLowerCase(Locale.ROOT).equals(value)) {
				return constant;
			}
		}

		throw new ToolException(name + " has to be one of: "
				+ Arrays.toString(type.getEnumConstants()).toLowerCase(Locale.ROOT) + ".");
	}

	static String fileName(String name, String value) {
		if (!Library.isValidName(value)) {
			throw new ToolException(name + " can only use a-z, 0-9, - and _, with up to 40 characters.");
		}

		return value;
	}

	static Path media(Library library, String name) throws IOException {
		return library.mediaFile(name).orElseThrow(() -> new ToolException("There is no file called " + name + " in " + library.media() + "."));
	}

	static String text(String name, String value) {
		if (value != null && (value.length() > MAX_TEXT || value.contains("\n"))) {
			throw new ToolException(name + " has to be one line with up to " + MAX_TEXT + " letters.");
		}

		return value;
	}

	/** @return null if there is none */
	static Integer color(String name, String value) {
		if (value == null) {
			return null;
		}

		if (!COLOR.matcher(value).matches()) {
			throw new ToolException(name + " has to look like #FFC83D.");
		}

		return Integer.parseInt(value.substring(1), 16);
	}

	static Double timeOfDay(String name, Double value) {
		return value == null ? null : Double.valueOf(number(name, value, 0, 24_000));
	}

	static OptionalDouble optional(Double value) {
		return value == null ? OptionalDouble.empty() : OptionalDouble.of(value);
	}

	static VideoSize size(Double width, Double height, Double fps, Boolean motionBlur, VideoSize fallback) {
		return new VideoSize(
				even("width", number("width", width, 320, 3840, fallback.width())),
				even("height", number("height", height, 320, 3840, fallback.height())),
				(int) number("fps", fps, 24, 60, fallback.fps()),
				flag(motionBlur, fallback.motionBlur()));
	}

	private static int even(String name, double value) {
		if (value % 2 != 0) {
			throw new ToolException(name + " has to be an even number.");
		}

		return (int) value;
	}

	static boolean flag(Boolean value, boolean fallback) {
		return value == null ? fallback : value;
	}

	private static String plain(double value) {
		return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
	}
}
