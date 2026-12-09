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

/** Tilts the held gun over while it reloads and knocks the magazine home near the end. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsAndItemsRendererMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void rainsstreamkit$reload(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand,
			@Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) PoseStack pose) {
		StreamKit kit = StreamKit.get();
		if (kit == null || hand != InteractionHand.MAIN_HAND || Guns.model(stack) == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Reload reload = kit.reload();
		float tilt = reload.tilt(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (tilt == 0) {
			return;
		}
		float side = mc.player != null && mc.player.getMainArm() == HumanoidArm.LEFT ? -1 : 1;
		float p = reload.progress();
		float knock = p >= 0.55f && p <= 0.75f ? (float) Math.sin(Math.PI * (p - 0.55f) / 0.2f) : 0;
		pose.translate(-0.1f * side * tilt, -0.08f * tilt - 0.05f * knock, 0.05f * tilt);
		pose.rotateDegrees(Axis.ZP, 35 * side * tilt);
		pose.rotateDegrees(Axis.XP, 18 * tilt - 8 * knock);
	}
}
