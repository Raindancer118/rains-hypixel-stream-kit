package de.raindancer118.streamkit.mc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.Casings;
import de.raindancer118.streamkit.zombies.Rockets;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/** Draws the casings as their 3D item models and tells their physics where the solid blocks are. */
public final class CasingRenderer {
	/** Model units to blocks: a pistol case comes out 5 cm long, a touch larger than life so it reads. */
	private static final float SCALE = 0.25f;
	/** The rocket comes out at the size it has in the launcher. */
	private static final float ROCKET_SCALE = 0.9f;

	private final ItemStackRenderState state = new ItemStackRenderState();
	private final Map<Casings.Kind, ItemStack> stacks = new EnumMap<>(Casings.Kind.class);
	private ItemStack rocket;

	public void submit(LevelRenderContext context, Casings casings) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || casings.all().isEmpty()) {
			return;
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack pose = context.poseStack();
		for (Casings.Casing c : casings.all()) {
			double x = Mth.lerp(partial, c.xo, c.x), y = Mth.lerp(partial, c.yo, c.y), z = Mth.lerp(partial, c.zo, c.z);
			BlockPos at = BlockPos.containing(x, y, z);
			int light = LightCoordsUtil.pack(mc.level.getBrightness(LightLayer.BLOCK, at), mc.level.getBrightness(LightLayer.SKY, at));
			pose.pushPose();
			pose.translate(x - camera.x, y - camera.y, z - camera.z);
			// the case lies along the barrel it came out of and turns end over end
			pose.rotateDegrees(Axis.YP, -c.yaw);
			pose.rotateDegrees(Axis.XP, Mth.lerp(partial, c.tumbleO, c.tumble));
			float size = SCALE * c.scale;
			pose.scale(size, size, size);
			mc.getItemModelResolver().updateForTopItem(state, stack(c.kind), ItemDisplayContext.FIXED, mc.level, null, 0);
			state.submit(pose, context.submitNodeCollector(), light, OverlayTexture.NO_OVERLAY, 0);
			pose.popPose();
		}
	}

	/** Fired rockets, nose first along the line they were shot on. */
	public void submit(LevelRenderContext context, Rockets rockets) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || rockets.flights().isEmpty()) {
			return;
		}
		if (rocket == null) {
			rocket = model("zombies/rocket");
		}
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack pose = context.poseStack();
		for (Rockets.Flight f : rockets.flights()) {
			double x = Mth.lerp(partial, f.xo, f.x), y = Mth.lerp(partial, f.yo, f.y), z = Mth.lerp(partial, f.zo, f.z);
			pose.pushPose();
			pose.translate(x - camera.x, y - camera.y, z - camera.z);
			// the model's nose points north; turn it to the shooter's facing, then tip it to their pitch
			pose.rotateDegrees(Axis.YP, 180 - f.yaw);
			pose.rotateDegrees(Axis.XP, -f.pitch);
			pose.scale(ROCKET_SCALE, ROCKET_SCALE, ROCKET_SCALE);
			mc.getItemModelResolver().updateForTopItem(state, rocket, ItemDisplayContext.FIXED, mc.level, null, 0);
			// a lit motor: drawn at full brightness
			state.submit(pose, context.submitNodeCollector(), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
			pose.popPose();
		}
	}

	/** A stick that draws one of the mod's item models; built on first use, as stacks need the bound registry. */
	public static ItemStack model(String path) {
		ItemStack stack = new ItemStack(Items.STICK);
		stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(StreamKit.MOD_ID, path));
		return stack;
	}

	/** Whether a fired rocket has hit something solid. */
	public static Rockets.Hit solid() {
		return (x, y, z) -> {
			Minecraft mc = Minecraft.getInstance();
			BlockPos pos = BlockPos.containing(x, y, z);
			VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
			return !shape.isEmpty() && shape.bounds().move(pos).inflate(0.05).contains(x, y, z);
		};
	}

	/** Built on first use: item stacks cannot exist before the item registry is bound. */
	private ItemStack stack(Casings.Kind kind) {
		return stacks.computeIfAbsent(kind, k -> model("zombies/" + k.model));
	}

	/** Solid blocks as the casing physics sees them. */
	public static Casings.World world() {
		return (x, y, z) -> {
			Minecraft mc = Minecraft.getInstance();
			BlockPos pos = BlockPos.containing(x, y, z);
			BlockState block = mc.level.getBlockState(pos);
			VoxelShape shape = block.getCollisionShape(mc.level, pos);
			if (shape.isEmpty()) {
				return Double.NaN;
			}
			double bottom = pos.getY() + shape.min(Direction.Axis.Y), top = pos.getY() + shape.max(Direction.Axis.Y);
			return y >= bottom && y < top ? top : Double.NaN;
		};
	}
}
