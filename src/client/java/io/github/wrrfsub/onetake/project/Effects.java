package io.github.wrrfsub.onetake.project;

import java.util.List;

/**
 * What makes a shot more than a camera movement.
 *
 * @param shake how much the camera shakes, as if somebody held it: 0 not at all, 1 a lot
 * @param moment where in the replay the shot starts, in seconds, or null outside of replays
 * @param follow who the camera moves along with, or null
 */
public record Effects(Pace pace, double shake, Look look, Transition transition, Sound sound, Text text, List<Role> roles,
		List<Burst> bursts, Double moment, Follow follow) {
	public static final Effects NONE = new Effects(Pace.NORMAL, 0, Look.NONE, Transition.CUT, Sound.NONE, Text.NONE, List.of(), List.of(), null, null);
	public static final int MAX_ROLES = 12;
	public static final int MAX_BURSTS = 60;

	public Effects {
		pace = pace == null ? Pace.NORMAL : pace;
		look = look == null ? Look.NONE : look;
		transition = transition == null ? Transition.CUT : transition;
		sound = sound == null ? Sound.NONE : sound;
		text = text == null ? Text.NONE : text;
		roles = roles == null ? List.of() : List.copyOf(roles);
		bursts = bursts == null ? List.of() : List.copyOf(bursts);
	}

	/** Without everything that is added when the video is cut. */
	Effects filmed() {
		return new Effects(pace, shake, Look.NONE, Transition.CUT, Sound.NONE, Text.NONE, roles, bursts, moment, follow);
	}

	/** The effects of the part before a cut. */
	Effects before(double second, double shotSeconds) {
		return new Effects(pace.before(second, shotSeconds), shake, look, transition, sound, text, roles,
				bursts.stream().filter(burst -> burst.at() < second).toList(), moment, follow);
	}

	/** The effects of what comes directly after a cut. */
	public Effects after(double second, double shotSeconds) {
		double gone = pace.worldSecond(second, shotSeconds);
		return new Effects(pace.after(second, shotSeconds), shake, look, Transition.CUT, Sound.NONE, Text.NONE,
				roles.stream().map(role -> new Role(role.performance(), role.start() + gone)).toList(),
				bursts.stream().filter(burst -> burst.at() >= second)
						.map(burst -> new Burst(burst.at() - second, burst.kind(), burst.position(), burst.color())).toList(),
				moment == null ? null : Double.valueOf(moment + gone), follow);
	}

	public Effects withPace(Pace pace) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withShake(double shake) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withLook(Look look) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withTransition(Transition transition) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withSound(Sound sound) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withText(Text text) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withRoles(List<Role> roles) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withBursts(List<Burst> bursts) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withMoment(Double moment) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}

	public Effects withFollow(Follow follow) {
		return new Effects(pace, shake, look, transition, sound, text, roles, bursts, moment, follow);
	}
}
