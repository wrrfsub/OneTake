package io.github.wrrfsub.onetake.project;

import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.github.wrrfsub.onetake.Resources;

/**
 * The colours of a shot. The numbers are in the files the game uses to show the look in the editor, so the finished
 * video looks the same.
 */
public enum Look {
	NONE, VIVID, WARM, COLD, FILM, DREAM, NIGHT, RETRO, NOIR;

	private static final double[] LUMA = {0.2126, 0.7152, 0.0722};

	private Values numbers;

	/** @param shadows added to dark parts, and {@code highlights} to bright ones */
	private record Values(double brightness, double contrast, double saturation, double[] shadows, double[] highlights) {
	}

	public String id() {
		return "look_" + name().toLowerCase(Locale.ROOT);
	}

	/** Changes a colour that is given as red, green and blue from 0 to 1. The shader look.fsh does the same. */
	public double[] apply(double... color) {
		Values look = numbers();
		double[] result = new double[3];
		double luma = 0;

		for (int i = 0; i < 3; i++) {
			double lit = Math.pow(color[i], 1 / look.brightness());
			result[i] = lit + (look.contrast() - 1) * (lit - 0.5) * 2 * lit * (1 - lit);
			luma += LUMA[i] * result[i];
		}

		for (int i = 0; i < 3; i++) {
			double tint = look.shadows()[i] * (1 - luma) * (1 - luma) + look.highlights()[i] * luma * luma;
			result[i] = Math.clamp(luma + (result[i] - luma) * look.saturation() + tint, 0, 1);
		}

		return result;
	}

	/** The same for a colour as RGB. */
	public int apply(int rgb) {
		double[] color = apply((rgb >> 16 & 0xFF) / 255.0, (rgb >> 8 & 0xFF) / 255.0, (rgb & 0xFF) / 255.0);
		return 0xFF000000 | (int) Math.round(color[0] * 255) << 16 | (int) Math.round(color[1] * 255) << 8 | (int) Math.round(color[2] * 255);
	}

	private synchronized Values numbers() {
		if (numbers == null) {
			numbers = read();
		}

		return numbers;
	}

	private Values read() {
		if (this == NONE) {
			return new Values(1, 1, 1, new double[3], new double[3]);
		}

		JsonObject file = JsonParser.parseString(Resources.read("post_effect/" + id() + ".json")).getAsJsonObject();
		JsonArray numbers = file.getAsJsonArray("passes").get(0).getAsJsonObject().getAsJsonObject("uniforms").getAsJsonArray("LookConfig");
		return new Values(number(numbers, 0), number(numbers, 1), number(numbers, 2), color(numbers, 3), color(numbers, 4));
	}

	private static JsonElement value(JsonArray numbers, int index) {
		return numbers.get(index).getAsJsonObject().get("value");
	}

	private static double number(JsonArray numbers, int index) {
		return value(numbers, index).getAsDouble();
	}

	private static double[] color(JsonArray numbers, int index) {
		return value(numbers, index).getAsJsonArray().asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
	}
}
