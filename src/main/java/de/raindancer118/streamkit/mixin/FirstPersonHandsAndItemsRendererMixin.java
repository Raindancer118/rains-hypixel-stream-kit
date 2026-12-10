package de.raindancer118.streamkit.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.mc.CasingRenderer;
import de.raindancer118.streamkit.mc.Guns;
import de.raindancer118.streamkit.zombies.Ports;
import de.raindancer118.streamkit.zombies.Pump;
import de.raindancer118.streamkit.zombies.Reload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws the own gun's motion: the kick back after a shot, and while it reloads the muzzle dipping and the gun
 * canting inwards, with the magazine knocked home near the end. The pistol slide and the shotgun pump are drawn here
 * on their own so they cycle after a shot, and the ejection port is noted so the case leaves from where the gun is on screen.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsAndItemsRendererMixin {
	/** The rocket's length in the hand: 10.4 model units at the launcher's first-person scale of 0.7. */
	@Unique
	private static final float ROUND_LENGTH = 10.4f / 16 * 0.7f;
	@Unique
	private static final ItemStackRenderState ROUND = new ItemStackRenderState();
	@Unique
	private static ItemStack round;
	@Unique
	private static final ItemStackRenderState MOVING = new ItemStackRenderState();
	@Unique
	private static final Map<String, ItemStack> MOVING_STACKS = new HashMap<>();

	@Unique
	private static ItemStack round() {
		if (round == null) {
			round = CasingRenderer.model("zombies/rocket_launcher_round");
		}
		return round;
	}

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void rainsstreamkit$gunMotion(CallbackInfo ci, @Local(argsOnly = true) InteractionHand hand,
			@Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) PoseStack pose,
			@Local(argsOnly = true) SubmitNodeCollector collector, @Local(argsOnly = true) int light) {
		StreamKit kit = StreamKit.get();
		if (kit == null || Guns.model(stack) == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float side = mc.player != null && mc.player.getMainArm() == HumanoidArm.LEFT ? -1 : 1;
		if (hand != InteractionHand.MAIN_HAND) {
			// an off-hand gun is drawn without its moving part as well, so it still needs it, at rest
			String moving = Guns.moving(stack);
			if (moving != null) {
				submitMoving(mc, moving, pose, collector, light, -side, 0);
			}
			return;
		}

		float kick = kit.config().recoil ? kit.recoil().kick(partial) : 0;
		if (kick > 0) {
			// +z is towards the camera, +x rotation lifts the muzzle
			pose.translate(0, 0.02f * kick, 0.14f * kick);
			pose.rotateDegrees(Axis.XP, 9 * kick);
		}

		Reload reload = kit.reload();
		float tilt = kit.config().reloadTilt ? reload.tilt(partial) : 0;
		if (Guns.rocketLauncher(stack)) {
			// the launcher tips its muzzle up and the next rocket is pushed into the front of the tube
			if (tilt > 0) {
				pose.translate(0, -0.08f * tilt, 0.04f * tilt);
				pose.rotateDegrees(Axis.XP, 22 * tilt);
			}
			float loaded = mc.player == null ? 1 : Guns.loaded(stack, mc.player);
			if (loaded > 0 && loaded < 1) {
				ItemDisplayContext context = side > 0 ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
				mc.getItemModelResolver().updateForTopItem(ROUND, round(), context, mc.level, mc.player, 0);
				pose.pushPose();
				pose.translate(0, 0, -ROUND_LENGTH * (1 - loaded));
				ROUND.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
				pose.popPose();
			}
			return;
		}
		if (tilt > 0) {
			float p = reload.progress();
			float knock = p >= 0.55f && p <= 0.75f ? (float) Math.sin(Math.PI * (p - 0.55f) / 0.2f) : 0;
			pose.translate(-0.05f * side * tilt, -0.07f * tilt + 0.03f * knock, 0);
			pose.rotateDegrees(Axis.ZP, -24 * side * tilt);
			pose.rotateDegrees(Axis.XP, -10 * tilt + 5 * knock);
		}
		String gun = Guns.gun(stack);
		String moving = Guns.moving(stack);
		if (moving != null) {
			// slide and pump cycle with every shot, also with the kick turned off
			float back = Pump.pumped(gun)
					? Pump.TRAVEL * kit.pump().back(mc.level.getGameTime(), partial)
					: Ports.slideBack(kit.recoil().kick(partial), kit.recoil().strength());
			submitMoving(mc, moving, pose, collector, light, side, back);
		}
		float[] port = kit.ports().inHand(gun, side < 0);
		if (port != null) {
			Vector3f view = pose.last().pose().transformPosition(port[0], port[1], port[2], new Vector3f());
			// the hand's pose space is the view turned half round the vertical axis
			kit.handPort(gun, view.set(-view.x, view.y, -view.z));
		}
	}

	@Unique
	private static void submitMoving(Minecraft mc, String model, PoseStack pose, SubmitNodeCollector collector, int light,
			float side, float back) {
		ItemStack part = MOVING_STACKS.computeIfAbsent(model, CasingRenderer::model);
		ItemDisplayContext context = side > 0 ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
		mc.getItemModelResolver().updateForTopItem(MOVING, part, context, mc.level, mc.player, 0);
		pose.pushPose();
		// +z is towards the camera, which is back along the barrel
		pose.translate(0, 0, back);
		MOVING.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
		pose.popPose();
	}
}
