package io.github.wrrfsub.onetake.editor;

import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.EffectGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

import io.github.wrrfsub.onetake.mixin.FontAccessor;

/** The typefaces of the editor. The game draws them like its own font, so widgets of the game can use them too. */
enum Type {
	TEXT(-2), STRONG(-2), SMALL(-3), ICON(1);

	private static int scale = 1;

	private final int offset;
	private final Font[] fonts = new Font[2];

	/** @param offset from the middle of the line to where the game starts to draw */
	Type(int offset) {
		this.offset = offset;
	}

	/** Letters are drawn twice as sharp if a pixel of the editor is more than one on the screen. */
	static void setScale(int guiScale) {
		scale = guiScale;
	}

	Font font() {
		int sharpness = scale > 1 ? 1 : 0;

		if (fonts[sharpness] == null) {
			String name = name().toLowerCase(Locale.ROOT) + (sharpness == 1 ? "_2x" : "");
			fonts[sharpness] = load(new FontDescription.Resource(Identifier.fromNamespaceAndPath("onetake", name)));
		}

		return fonts[sharpness];
	}

	int width(String text) {
		return font().width(text);
	}

	int offset() {
		return offset;
	}

	private static Font load(FontDescription description) {
		Font.Provider original = ((FontAccessor) Minecraft.getInstance().font).onetake$provider();
		return new Font(new Font.Provider() {
			@Override
			public GlyphSource glyphs(FontDescription wanted) {
				return original.glyphs(wanted.equals(FontDescription.DEFAULT) ? description : wanted);
			}

			@Override
			public EffectGlyph effect() {
				return original.effect();
			}
		});
	}
}
