package io.github.wrrfsub.onetake.acting;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;

/**
 * How somebody looks.
 *
 * @param name a word that stands for one of the skins the game comes with, or the name of a real player
 * @param textures the skin of the real player as Mojang tells it, or null
 * @param signature proves that the textures are from Mojang
 */
public record Skin(String name, String textures, String signature) {
	private static final String TEXTURES = "textures";

	public static Skin builtIn(String word) {
		return new Skin(word, null, null);
	}

	/** @return null if Mojang doesn't know a skin for them */
	public static Skin of(GameProfile player) {
		return player.properties().get(TEXTURES).stream().findFirst()
				.map(textures -> new Skin(player.name(), textures.value(), textures.signature())).orElse(null);
	}

	public boolean isBuiltIn() {
		return textures == null;
	}

	UUID id() {
		return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
	}

	public GameProfile profile() {
		return new GameProfile(id(), name, new PropertyMap(ImmutableMultimap.of(TEXTURES, new Property(TEXTURES, textures, signature))));
	}
}
