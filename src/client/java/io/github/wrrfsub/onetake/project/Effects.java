package io.github.wrrfsub.onetake.project;

import java.util.List;

/**
 * What makes a shot more than a camera movement.
 *
 * @param speed how fast time goes by in the world: 1 is normal, 0 stands still
 * @param shake how much the camera shakes, as if somebody held it: 0 not at all, 1 a lot
 * @param title text over the picture, or null
 * @param subtitle smaller text below the title, or null
 * @param moment where in the replay the shot starts, in seconds, or null outside of replays
 * @param follow who the camera moves along with, or null
 */
public record Effects(double speed, double shake, Transition transition, String title, String subtitle, List<Role> roles, Double moment,
		Follow follow) {
	public static final Effects NONE = new Effects(1, 0, Transition.CUT, null, null, List.of(), null, null);
	public static final double MAX_SPEED = 8;
	public static final int MAX_ROLES = 12;

	public Effects {
		transition = transition == null ? Transition.CUT : transition;
		roles = roles == null ? List.of() : List.copyOf(roles);
	}

	public boolean hasText() {
		return title != null || subtitle != null;
	}

	/** Without everything that is added when the video is cut. */
	Effects filmed() {
		return new Effects(speed, shake, Transition.CUT, null, null, roles, moment, follow);
	}

	/** The effects of what comes directly after a shot with these effects. */
	public Effects after(double seconds) {
		return new Effects(speed, shake, Transition.CUT, null, null,
				roles.stream().map(role -> new Role(role.performance(), role.start() + seconds * speed)).toList(),
				moment == null ? null : Double.valueOf(moment + seconds * speed), follow);
	}

	public Effects withSpeed(double speed) {
		return new Effects(speed, shake, transition, title, subtitle, roles, moment, follow);
	}

	public Effects withShake(double shake) {
		return new Effects(speed, shake, transition, title, subtitle, roles, moment, follow);
	}

	public Effects withTransition(Transition transition) {
		return new Effects(speed, shake, transition, title, subtitle, roles, moment, follow);
	}

	/** Empty texts are no texts. */
	public Effects withText(String title, String subtitle) {
		return new Effects(speed, shake, transition, orNull(title), orNull(subtitle), roles, moment, follow);
	}

	public Effects withRoles(List<Role> roles) {
		return new Effects(speed, shake, transition, title, subtitle, roles, moment, follow);
	}

	public Effects withMoment(Double moment) {
		return new Effects(speed, shake, transition, title, subtitle, roles, moment, follow);
	}

	public Effects withFollow(Follow follow) {
		return new Effects(speed, shake, transition, title, subtitle, roles, moment, follow);
	}

	private static String orNull(String text) {
		return text == null || text.isBlank() ? null : text.strip();
	}
}
