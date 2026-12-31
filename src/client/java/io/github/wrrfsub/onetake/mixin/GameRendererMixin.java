package io.github.wrrfsub.onetake.mixin;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.wrrfsub.onetake.studio.Studio;

/**
 * Lets the world have another size than the window. While the editor is open, the world is drawn into a picture of its
 * own, so that the editor around it stays sharp whatever is filmed.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Shadow
	@Final
	@Mutable
	private RenderTarget mainRenderTarget;

	@Shadow
	@Final
	private GameRenderState gameRenderState;

	@Unique
	private RenderTarget onetake$world;

	@Unique
	private RenderTarget onetake$window;

	@Shadow
	public abstract void resize(int width, int height);

	@Inject(method = "update", at = @At("HEAD"))
	private void onetake$beginWorld(CallbackInfo ci) {
		Studio.get().beginWorld();
	}

	@Inject(method = "extract", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
	private void onetake$endWorld(CallbackInfo ci) {
		Studio.get().endWorld();
	}

	@Inject(method = "render*", at = @At("HEAD"))
	private void onetake$drawWorldApart(CallbackInfo ci) {
		if (Studio.get().hasMonitor()) {
			if (onetake$world == null) {
				onetake$world = new MainTarget(1, 1);
			}

			onetake$window = mainRenderTarget;
			mainRenderTarget = onetake$world;
		} else if (onetake$world != null) {
			onetake$world.destroyBuffers();
			onetake$world = null;
			resize(gameRenderState.windowRenderState.width, gameRenderState.windowRenderState.height);
		}
	}

	@Inject(method = "render*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
	private void onetake$endFrame(CallbackInfo ci) {
		Studio.get().endFrame(mainRenderTarget);

		if (onetake$window == null) {
			return;
		}

		mainRenderTarget = onetake$window;
		onetake$window = null;
		Window window = Minecraft.getInstance().getWindow();
		gameRenderState.windowRenderState.width = window.getWidth();
		gameRenderState.windowRenderState.height = window.getHeight();

		if (mainRenderTarget.width != window.getWidth() || mainRenderTarget.height != window.getHeight()) {
			mainRenderTarget.resize(window.getWidth(), window.getHeight());
		}
	}
}
