package io.github.wrrfsub.onetake.acting;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Everybody who acts in a shot. They are in the world until this is closed. */
public final class Cast implements AutoCloseable {
	/** The game never uses negative numbers for entities. Nobody gets the same one, because the editor and the studio both have a cast. */
	private static int nextId = -7_000_000;

	/** @param start where in the performance the shot starts, in seconds */
	public record Member(Performance performance, double start) {
	}

	private final ClientLevel level;
	private final List<Actor> actors = new ArrayList<>();
	private List<Performance> performances = List.of();

	public Cast(ClientLevel level) {
		this.level = level;
	}

	/** @param worldSecond how much time has gone by in the world since the start of the shot */
	public void show(List<Member> members, double worldSecond) {
		Minecraft minecraft = Minecraft.getInstance();
		List<Performance> wanted = members.stream().map(Member::performance).toList();

		if (minecraft.player == null || minecraft.level != level) {
			return;
		}

		if (!isShowing(wanted)) {
			close();
			performances = wanted;

			for (Performance performance : wanted) {
				Actor actor = new Actor(level, minecraft.player, performance, nextId--);
				actors.add(actor);
				level.addEntity(actor);
			}
		}

		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);

		for (int i = 0; i < actors.size(); i++) {
			actors.get(i).show(members.get(i).start() + worldSecond, partialTick);
		}
	}

	private boolean isShowing(List<Performance> wanted) {
		boolean same = wanted.size() == performances.size();

		for (int i = 0; same && i < wanted.size(); i++) {
			same = wanted.get(i) == performances.get(i);
		}

		return same;
	}

	@Override
	public void close() {
		actors.forEach(actor -> level.removeEntity(actor.getId(), Entity.RemovalReason.DISCARDED));
		actors.clear();
		performances = List.of();
	}
}
