package io.github.wrrfsub.onetake.acting;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.JsonElement;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.mixin.LivingEntityAccessor;
import io.github.wrrfsub.onetake.mixin.WalkAnimationStateAccessor;

/** Looks like the player and does what a {@link Performance} says. Only this client sees it. */
class Actor extends RemotePlayer {
	private static final int USING_ITEM = 1;
	private static final int USING_OFFHAND = 2;

	private final Performance performance;
	private final LocalPlayer player;
	private final List<Map<EquipmentSlot, ItemStack>> outfits;
	private int outfit = -1;
	private int capeTick = -1;
	private float swung;

	Actor(ClientLevel level, LocalPlayer player, Performance performance, int id) {
		super(level, new GameProfile(UUID.randomUUID(), player.getGameProfile().name()));
		this.player = player;
		this.performance = performance;
		this.outfits = performance.outfits().stream().map(this::unpack).toList();
		setId(id);
		noPhysics = true;
		getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, player.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
		setMainArm(player.getMainArm());
	}

	/** Nothing happens by itself, only what {@link #show} says. */
	@Override
	public void tick() {
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public float getSwingAnimation(float partialTick) {
		return swung;
	}

	/** The same as {@link #getSwingAnimation} in 26.2. */
	public float getAttackAnim(float partialTick) {
		return swung;
	}

	@Override
	protected PlayerInfo getPlayerInfo() {
		return Minecraft.getInstance().getConnection() == null ? null
				: Minecraft.getInstance().getConnection().getPlayerInfo(player.getUUID());
	}

	@Override
	public PlayerSkin getSkin() {
		return performance.skin() == null ? super.getSkin()
				: DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(performance.skin().getBytes(StandardCharsets.UTF_8)));
	}

	/** @param partialTick what the game will use to draw the frame, because some movements can only be set for a whole tick */
	void show(double second, float partialTick) {
		Moment moment = performance.at(second);
		setPos(moment.position());
		setYRot(moment.yaw());
		setXRot(moment.pitch());
		yHeadRot = moment.yaw();
		yBodyRot = moment.bodyYaw();
		setOldPosAndRot();
		yHeadRotO = yHeadRot;
		yBodyRotO = yBodyRot;

		WalkAnimationStateAccessor legs = (WalkAnimationStateAccessor) walkAnimation;
		legs.onetake$setSpeedOld(moment.pace());
		walkAnimation.setSpeed(moment.pace());
		legs.onetake$setPosition(moment.stride() + moment.pace() * (1 - partialTick));

		InteractionHand hand = moment.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;

		if (moment.swing() > 0 && Swing.hand(this) != hand) {
			Swing.start(this, hand);
		}

		swung = moment.swing();

		LivingEntityAccessor body = (LivingEntityAccessor) this;
		body.onetake$setSwimAmount(moment.swim());
		body.onetake$setSwimAmountO(moment.swim());
		setPose(moment.pose());
		setShiftKeyDown(moment.pose() == Pose.CROUCHING);
		setSwimming(moment.pose() == Pose.SWIMMING);
		setSharedFlag(FLAG_FALL_FLYING, moment.gliding());
		tickCount = (int) (second * Performance.TICKS_PER_SECOND);
		fallFlyTicks = moment.gliding() ? Performance.TICKS_PER_SECOND : 0;
		dress(moment.outfit());
		use(moment, hand);
		moveCape(moment.position());
	}

	private void dress(int wanted) {
		if (wanted == outfit) {
			return;
		}

		outfit = wanted;

		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (canUseSlot(slot)) {
				setItemSlot(slot, outfits.get(wanted).getOrDefault(slot, ItemStack.EMPTY));
			}
		}
	}

	private void use(Moment moment, InteractionHand hand) {
		boolean using = moment.using() > 0;
		setLivingEntityFlag(USING_ITEM, using);
		setLivingEntityFlag(USING_OFFHAND, using && moment.offhand());
		useItem = using ? getItemInHand(hand) : ItemStack.EMPTY;
		useItemRemaining = moment.using();
	}

	private void moveCape(Vec3 position) {
		if (capeTick != tickCount) {
			capeTick = tickCount;
			avatarState().tick(position, Vec3.ZERO);
		}
	}

	private Map<EquipmentSlot, ItemStack> unpack(Map<EquipmentSlot, JsonElement> packed) {
		Map<EquipmentSlot, ItemStack> items = new EnumMap<>(EquipmentSlot.class);
		packed.forEach((slot, json) -> ItemStack.CODEC.parse(registryAccess().createSerializationContext(JsonOps.INSTANCE), json)
				.ifSuccess(stack -> items.put(slot, stack)));
		return items;
	}
}
