package de.raindancer118.streamkit.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.mc.Guns;
import de.raindancer118.streamkit.zombies.Reload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the own gun's motion: the kick back after a shot, and while it reloads the muzzle dipping and the gun
 * canting inwards, with the magazine knocked home near the end.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsAndItemsRendererMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void rainsstreamkit$gunMotion(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand,
			@Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) PoseStack pose) {
		StreamKit kit = StreamKit.get();
		if (kit == null || hand != InteractionHand.MAIN_HAND || Guns.model(stack) == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float side = mc.player != null && mc.player.getMainArm() == HumanoidArm.LEFT ? -1 : 1;

		float kick = kit.config().recoil ? kit.recoil().kick(partial) : 0;
		if (kick > 0) {
			// +z is towards the camera, +x rotation lifts the muzzle
			pose.translate(0, 0.02f * kick, 0.14f * kick);
			pose.rotateDegrees(Axis.XP, 9 * kick);
		}

		Reload reload = kit.reload();
		float tilt = kit.config().reloadTilt ? reload.tilt(partial) : 0;
		if (tilt == 0) {
			return;
		}
		float p = reload.progress();
		float knock = p >= 0.55f && p <= 0.75f ? (float) Math.sin(Math.PI * (p - 0.55f) / 0.2f) : 0;
		pose.translate(-0.05f * side * tilt, -0.07f * tilt + 0.03f * knock, 0);
		pose.rotateDegrees(Axis.ZP, -24 * side * tilt);
		pose.rotateDegrees(Axis.XP, -10 * tilt + 5 * knock);
	}
}
