package io.github.wrrfsub.onetake.studio;

import java.lang.reflect.Field;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ParticleStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shows all particles and the rain until it's closed, even if the player turned them off to make the game faster. */
public final class Particles implements AutoCloseable {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");

	private final ParticleStatus status = Minecraft.getInstance().options.particles().get();
	private final boolean particles = setSodiumExtra("particleSettings", "particles", true);
	private final boolean rain = setSodiumExtra("detailSettings", "rainSnow", true);

	public Particles() {
		Minecraft.getInstance().options.particles().set(ParticleStatus.ALL);
	}

	/** @return what it was before */
	private static boolean setSodiumExtra(String group, String setting, boolean value) {
		if (!FabricLoader.getInstance().isModLoaded("sodium-extra")) {
			return true;
		}

		try {
			Object options = Class.forName("me.flashyreese.mods.sodiumextra.client.SodiumExtraClientMod").getMethod("options").invoke(null);
			Object settings = options.getClass().getField(group).get(options);
			Field field = settings.getClass().getField(setting);
			boolean before = field.getBoolean(settings);
			field.setBoolean(settings, value);
			return before;
		} catch (ReflectiveOperationException e) {
			LOGGER.warn("OneTake doesn't know this version of Sodium Extra, so particles or rain can be missing in videos", e);
			return true;
		}
	}

	@Override
	public void close() {
		Minecraft.getInstance().options.particles().set(status);
		setSodiumExtra("particleSettings", "particles", particles);
		setSodiumExtra("detailSettings", "rainSnow", rain);
	}
}
