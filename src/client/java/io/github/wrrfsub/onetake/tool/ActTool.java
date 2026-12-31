package io.github.wrrfsub.onetake.tool;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.google.gson.JsonElement;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import io.github.wrrfsub.onetake.acting.Moment;
import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Recorder;
import io.github.wrrfsub.onetake.acting.Script;
import io.github.wrrfsub.onetake.acting.Skin;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.video.Library;

final class ActTool extends RecordTool<ActTool.Input> {
	private static final int MAX_PLACES = 40;
	private static final int MAX_PEOPLE = 40;
	private static final double WIDEST_CROWD = 24;
	private static final double LONGEST_STAY = 60;
	private static final double STEP_UP = 1.3;
	private static final double DEEPEST_FALL = 24;
	private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
	private static final double UNEVEN_START = 0.7;
	private static final long SKIN_PATIENCE_SECONDS = 15;

	record Input(String name, List<List<Double>> path, String gait, Boolean jump, String action, List<Double> lookAt, Double delay, Double stay,
			Boolean vanish, Integer count, Double spread, String skin, String playerSkin, Outfit outfit) {
	}

	record Outfit(String mainHand, String offHand, String head, String chest, String legs, String feet) {
		private Map<EquipmentSlot, String> bySlot() {
			Map<EquipmentSlot, String> items = new EnumMap<>(EquipmentSlot.class);
			items.put(EquipmentSlot.MAINHAND, mainHand);
			items.put(EquipmentSlot.OFFHAND, offHand);
			items.put(EquipmentSlot.HEAD, head);
			items.put(EquipmentSlot.CHEST, chest);
			items.put(EquipmentSlot.LEGS, legs);
			items.put(EquipmentSlot.FEET, feet);
			items.values().removeIf(item -> item == null || item.isBlank());
			return items;
		}
	}

	private final Library library;

	ActTool(Library library) {
		super("act", Input.class);
		this.library = library;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		String name = Arguments.fileName("name", input.name());
		Script script = script(input);
		int count = input.count() == null ? 1 : (int) Arguments.number("count", input.count().doubleValue(), 1, MAX_PEOPLE);
		double spread = Arguments.number("spread", input.spread(), 0, WIDEST_CROWD, Math.sqrt(count) * 0.9);
		String word = Arguments.text("skin", input.skin());
		Skin skin = input.playerSkin() != null ? skinOf(input.playerSkin()) : word == null ? null : Skin.builtIn(word);
		boolean vanishes = Arguments.flag(input.vanish(), false);

		List<String> surprises = new ArrayList<>();
		List<Performance> people = Game.callWithCamera(() -> {
			Minecraft minecraft = Minecraft.getInstance();
			Map<EquipmentSlot, JsonElement> outfit = outfit(input, minecraft);
			List<Performance> performances = new ArrayList<>();

			for (int i = 0; i < count; i++) {
				Skin own = count == 1 || skin != null && !skin.isBuiltIn() ? skin : Skin.builtIn((word == null ? name : word) + i);
				Script part = i == 0 && count == 1 ? script : script.by(i, placeInCrowd(i, count, spread), UNEVEN_START * (i * 7 % 10) / 10);
				performances.add(part.perform(place -> ground(minecraft.level, place), outfit, own, vanishes));
			}

			surprises.addAll(surprises(minecraft.level, script));
			return performances;
		});

		library.save(name, people);
		return ToolResult.text(describe(name, people) + String.join("", surprises));
	}

	private static Script script(Input input) {
		List<Vec3> path = new ArrayList<>();

		for (List<Double> place : Arguments.list("path", input.path(), MAX_PLACES)) {
			path.add(Arguments.position("Place " + (path.size() + 1), place));
		}

		return new Script(path,
				Arguments.choice("gait", input.gait(), Script.Gait.class, Script.Gait.WALK),
				Arguments.choice("action", input.action(), Script.Deed.class, Script.Deed.NONE),
				input.lookAt() == null ? null : Arguments.position("look_at", input.lookAt()),
				Arguments.number("delay", input.delay(), 0, LONGEST_STAY, 0),
				Arguments.number("stay", input.stay(), 0, LONGEST_STAY, 1),
				Arguments.flag(input.jump(), false), 0);
	}

	/** Spreads people evenly in a circle, without rows. */
	private static Vec3 placeInCrowd(int index, int count, double spread) {
		double distance = spread * Math.sqrt((index + 0.5) / count);
		return new Vec3(Math.cos(index * GOLDEN_ANGLE) * distance, 0, Math.sin(index * GOLDEN_ANGLE) * distance);
	}

	/** Asks Mojang how a player looks, and loads the skin, so that it's there in the first shot. */
	private static Skin skinOf(String player) throws Exception {
		Arguments.text("player_skin", player);
		Optional<GameProfile> profile = Minecraft.getInstance().services().profileResolver().fetchByName(player);
		Skin skin = profile.map(Skin::of).orElseThrow(() -> new ToolException(
				"No skin found for a player called " + player + ". Check the name, or use skin for one of the skins of the game."));

		try {
			Game.call(() -> Minecraft.getInstance().getSkinManager().get(skin.profile())).get(SKIN_PATIENCE_SECONDS, TimeUnit.SECONDS);
		} catch (TimeoutException e) {
			throw new ToolException("The skin of " + player + " didn't load in time. Try again.");
		}

		return skin;
	}

	private static Map<EquipmentSlot, JsonElement> outfit(Input input, Minecraft minecraft) {
		Map<EquipmentSlot, JsonElement> outfit = input.outfit() == null ? Recorder.outfitOf(minecraft.player) : new EnumMap<>(EquipmentSlot.class);
		HolderLookup.Provider registries = minecraft.level.registryAccess();

		if (input.outfit() != null) {
			input.outfit().bySlot().forEach((slot, item) -> Recorder.pack(item(item, registries), registries).ifPresent(json -> outfit.put(slot, json)));
		}

		if (Script.Gait.GLIDE.name().toLowerCase(Locale.ROOT).equals(input.gait())) {
			Recorder.pack(item("elytra", registries), registries).ifPresent(json -> outfit.put(EquipmentSlot.CHEST, json));
		}

		return outfit;
	}

	private static ItemStack item(String text, HolderLookup.Provider registries) {
		try {
			return new ItemParser(registries).parse(new StringReader(text)).createItemStack(1);
		} catch (CommandSyntaxException e) {
			throw new ToolException("There is no item " + text + ": " + e.getMessage() + ". Write items like in the give command, for example diamond_sword.");
		}
	}

	private static String describe(String name, List<Performance> people) {
		Performance first = people.getFirst();
		Moment end = first.at(first.seconds());
		return String.format(Locale.ROOT,
				"%s takes %.1f s%s and ends at [%.1f, %.1f, %.1f]. Use it in the cast of a shot, and check the pictures: they go straight and don't avoid walls.",
				name, people.stream().mapToDouble(Performance::seconds).max().orElseThrow(), people.size() == 1 ? "" : " with " + people.size() + " people",
				end.position().x, end.position().y, end.position().z);
	}

	/** What the AI should know about the places it chose, because it can't see them. */
	private static List<String> surprises(Level level, Script script) {
		List<String> surprises = new ArrayList<>();

		if (!script.gait().usesGround()) {
			return surprises;
		}

		for (int i = 0; i < script.path().size(); i++) {
			Vec3 place = script.path().get(i);
			Vec3 ground = ground(level, place);
			String name = "\n- Place " + (i + 1) + " ";

			if (!level.getFluidState(BlockPos.containing(ground.add(0, 0.5, 0))).isEmpty()) {
				surprises.add(name + "is in water or lava.");
			} else if (!level.noCollision(EntityTypes.PLAYER.getDimensions().makeBoundingBox(ground.add(0, 0.1, 0)))) {
				surprises.add(name + "is inside of blocks.");
			} else if (place.y - ground.y > STEP_UP) {
				surprises.add(String.format(Locale.ROOT, "%sis in the air. The ground there is at %.1f.", name, ground.y));
			}
		}

		return surprises;
	}

	private static Vec3 ground(Level level, Vec3 place) {
		BlockHitResult hit = level.clip(new ClipContext(place.add(0, STEP_UP, 0), place.add(0, -DEEPEST_FALL, 0),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS || hit.isInside() ? place : new Vec3(place.x, hit.getLocation().y, place.z);
	}
}
