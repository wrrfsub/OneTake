package io.github.wrrfsub.onetake;

import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.MixinEnvironment;

class MixinTest {
	@Test
	void everyMixinFindsItsTarget() {
		MixinEnvironment.getCurrentEnvironment().audit();
	}
}
