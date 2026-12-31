package io.github.wrrfsub.onetake.acting;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Writes down what the player does, tick by tick. */
public final class Recorder {
	private final List<Moment> moments = new ArrayList<>();
	private final List<Map<EquipmentSlot, JsonElement>> outfits = new ArrayList<>();
	private Map<EquipmentSlot, ItemStack> worn = Map.of();

	public void record(LocalPlayer player) {
		notice(player);
		InteractionHand hand = player.isUsingItem() ? player.getUsedItemHand() : Swing.hand(player);
		moments.add(new Moment(player.position(), player.getYRot(), player.yBodyRot, player.getXRot(),
				player.walkAnimation.position(), player.walkAnimation.speed(), Swing.progress(player), hand == InteractionHand.OFF_HAND,
				player.getSwimAmount(1), player.getPose(), player.isFallFlying(),
				player.isUsingItem() ? Math.max(1, player.getUseItemRemainingTicks()) : 0, outfits.size() - 1));
	}

	public double seconds() {
		return (double) moments.size() / Performance.TICKS_PER_SECOND;
	}

	public boolean isFull() {
		return moments.size() >= Performance.MAX_TICKS;
	}

	public boolean isEmpty() {
		return moments.isEmpty();
	}

	public Performance finish() {
		return new Performance(moments, outfits, null, false).trimmed();
	}

	/** With the time in which nothing happens. */
	public Performance untrimmed() {
		return new Performance(moments, outfits, null, false);
	}

	/** What the player wears and holds right now. */
	public static Map<EquipmentSlot, JsonElement> outfitOf(LocalPlayer player) {
		Map<EquipmentSlot, JsonElement> outfit = new EnumMap<>(EquipmentSlot.class);
		wornBy(player).forEach((slot, stack) -> pack(stack, player.registryAccess()).ifPresent(json -> outfit.put(slot, json)));
		return outfit;
	}

	/** Writes an item as it's saved in performances. */
	public static Optional<JsonElement> pack(ItemStack stack, HolderLookup.Provider registries) {
		return ItemStack.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), stack).result();
	}

	private static Map<EquipmentSlot, ItemStack> wornBy(LocalPlayer player) {
		Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);

		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (!player.getItemBySlot(slot).isEmpty()) {
				worn.put(slot, player.getItemBySlot(slot).copy());
			}
		}

		return worn;
	}

	private void notice(LocalPlayer player) {
		Map<EquipmentSlot, ItemStack> now = wornBy(player);
		boolean same = !outfits.isEmpty() && now.keySet().equals(worn.keySet())
				&& now.entrySet().stream().allMatch(entry -> ItemStack.matches(entry.getValue(), worn.get(entry.getKey())));

		if (!same) {
			worn = now;
			outfits.add(outfitOf(player));
		}
	}
}
