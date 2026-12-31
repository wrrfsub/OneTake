package io.github.wrrfsub.onetake.acting;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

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
public class Actor extends RemotePlayer {
	private static final int USING_ITEM = 1;
	private static final int USING_OFFHAND = 2;
	private static final int DEATH_TICKS = 20;
	private static final Vec3 NOWHERE = new Vec3(0, -10_000, 0);

	private final Performance performance;
	private final UUID player;
	private final List<Map<EquipmentSlot, ItemStack>> outfits;
	private final Supplier<PlayerSkin> skin;
	private int outfit = -1;
	private int capeTick = -1;
	private float swung;

	Actor(ClientLevel level, LocalPlayer player, Performance performance, int id) {
		this(level, player.getUUID(), player.getGameProfile().name(), performance, id);
		getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, player.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
		setMainArm(player.getMainArm());
	}

	private Actor(ClientLevel level, UUID player, String name, Performance performance, int id) {
		super(level, new GameProfile(UUID.randomUUID(), name));
		this.player = player;
		this.performance = performance;
		this.outfits = performance.outfits().stream().map(outfit -> unpack(level, outfit)).toList();
		this.skin = skinOf(performance.skin());
		setId(id);
		noPhysics = true;
	}

	/** Somebody who doesn't have to be the player in front of the screen. They look like themselves if the server told who they are. */
	public static Actor of(ClientLevel level, UUID player, String name, Performance performance, int id) {
		return new Actor(level, player, name, performance, id);
	}

	private static Supplier<PlayerSkin> skinOf(Skin skin) {
		if (skin == null) {
			return null;
		}

		return skin.isBuiltIn() ? () -> DefaultPlayerSkin.get(skin.id())
				: Minecraft.getInstance().getSkinManager().createLookup(skin.profile(), false);
	}

	/** Almost nothing happens by itself, only what {@link #show} says. */
	@Override
	public void tick() {
		hurtTime = Math.max(0, hurtTime - 1);
		deathTime = isDeadOrDying() ? Math.min(DEATH_TICKS, deathTime + 1) : 0;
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
				: Minecraft.getInstance().getConnection().getPlayerInfo(player);
	}

	@Override
	public PlayerSkin getSkin() {
		return skin == null ? super.getSkin() : skin.get();
	}

	/** @param partialTick what the game will use to draw the frame, because some movements can only be set for a whole tick */
	public void show(double second, float partialTick) {
		Moment moment = performance.at(second);
		setPos(performance.vanishes() && second > performance.seconds() ? moment.position().add(NOWHERE) : moment.position());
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

	private static Map<EquipmentSlot, ItemStack> unpack(ClientLevel level, Map<EquipmentSlot, JsonElement> packed) {
		Map<EquipmentSlot, ItemStack> items = new EnumMap<>(EquipmentSlot.class);
		packed.forEach((slot, json) -> ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(JsonOps.INSTANCE), json)
				.ifSuccess(stack -> items.put(slot, stack)));
		return items;
	}
}
