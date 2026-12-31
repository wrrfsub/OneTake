package io.github.wrrfsub.onetake.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CameraPoseTest {
	@ParameterizedTest
	@CsvSource({
			"0, 0, 5, 0, 0",
			"-5, 0, 0, 90, 0",
			"5, 0, 0, -90, 0",
			"0, -5, 5, 0, 45",
			"0, 5, 0, 0, -90",
	})
	void usesMinecraftAngles(double x, double y, double z, float yaw, float pitch) {
		CameraPose pose = CameraPose.lookingAt(Vec3.ZERO, new Vec3(x, y, z), 70, 0);

		assertEquals(yaw, pose.yaw(), 1.0E-4);
		assertEquals(pitch, pose.pitch(), 1.0E-4);
		assertEquals(0, pose.direction().distanceTo(new Vec3(x, y, z).normalize()), 1.0E-6);
	}
}
