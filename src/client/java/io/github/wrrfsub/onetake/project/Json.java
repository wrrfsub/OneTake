package io.github.wrrfsub.onetake.project;

import java.io.IOException;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import net.minecraft.world.phys.Vec3;

/** How projects and takes are written to files. */
public final class Json {
	public static final Gson GSON = new GsonBuilder().registerTypeAdapter(Vec3.class, new PositionAdapter()).create();

	private static final class PositionAdapter extends TypeAdapter<Vec3> {
		@Override
		public void write(JsonWriter out, Vec3 position) throws IOException {
			out.beginArray().value(position.x).value(position.y).value(position.z).endArray();
		}

		@Override
		public Vec3 read(JsonReader in) throws IOException {
			in.beginArray();
			Vec3 position = new Vec3(in.nextDouble(), in.nextDouble(), in.nextDouble());
			in.endArray();
			return position;
		}
	}

	private Json() {
	}
}
