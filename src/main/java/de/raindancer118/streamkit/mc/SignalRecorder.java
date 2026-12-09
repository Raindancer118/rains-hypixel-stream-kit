package de.raindancer118.streamkit.mc;

import de.raindancer118.streamkit.core.Describe;
import de.raindancer118.streamkit.zombies.ZombiesModule;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Feeds the game recording with everything a later fix might need: every packet Hypixel sends except the bulk
 * (terrain, light, entity movement), and snapshots of the gun, hotbar, you, mobs and other players. Entity movement
 * is covered by the once-a-second mob snapshot instead.
 */
public final class SignalRecorder {
	private static final Set<String> BULK = Set.of(
			"ClientboundLevelChunkWithLightPacket", "ClientboundLightUpdatePacket", "ClientboundForgetLevelChunkPacket",
			"ClientboundChunkBatchStartPacket", "ClientboundChunkBatchFinishedPacket", "ClientboundChunksBiomesPacket",
			"Pos", "Rot", "PosRot", "ClientboundMoveEntityPacket", "ClientboundRotateHeadPacket",
			"ClientboundSetEntityMotionPacket", "ClientboundEntityPositionSyncPacket", "ClientboundTeleportEntityPacket",
			"ClientboundKeepAlivePacket", "ClientboundBundleDelimiterPacket", "ClientboundSetChunkCacheCenterPacket",
			"ClientboundCommandsPacket", "ClientboundUpdateRecipesPacket", "ClientboundUpdateAdvancementsPacket",
			"ClientboundUpdateTagsPacket", "ClientboundRecipeBookAddPacket", "ClientboundDebugSamplePacket",
			"ClientboundPingPacket", "ClientboundPongResponsePacket", "ClientboundSetTimePacket");
	private static final double RANGE = 64;

	private SignalRecorder() {
	}

	/** Called on the network thread for every packet the client handles. */
	public static void packet(ZombiesModule zombies, Packet<?> packet) {
		if (!zombies.recording()) {
			return;
		}
		if (packet instanceof BundlePacket<?> bundle) {
			for (Packet<?> sub : bundle.subPackets()) {
				packet(zombies, sub);
			}
			return;
		}
		String name = packet.getClass().getName();
		String simple = packet.getClass().getSimpleName();
		// The integrated server sends through the same code; only what a server sends us is a signal.
		if (!name.contains("Clientbound") || BULK.contains(simple)) {
			return;
		}
		zombies.record("pkt", Describe.of(packet, SignalRecorder::special));
	}

	/** Once per client tick while a game is recorded. */
	public static void tick(ZombiesModule zombies, Minecraft mc, LocalPlayer me, long tick) {
		if (!zombies.recording()) {
			return;
		}
		ItemStack held = me.getInventory().getSelectedItem();
		zombies.gun(String.format(Locale.ROOT, "slot %d | %s | count %d | damage %d/%d | level %d | xp %.2f | cooldown %.2f",
				me.getInventory().getSelectedSlot(), held.isEmpty() ? "-" : held.getHoverName().getString(), held.getCount(),
				held.getDamageValue(), held.getMaxDamage(), me.experienceLevel, me.experienceProgress,
				me.getAttackStrengthScale(0)));
		List<String> bar = new ArrayList<>();
		for (int i = 0; i < 9; i++) {
			bar.add(stack(me.getInventory().getItem(i)));
		}
		zombies.recordChanged("hotbar", String.join(" | ", bar));
		zombies.recordChanged("input", "use=" + mc.options.keyUse.isDown() + " attack=" + mc.options.keyAttack.isDown()
				+ " sneak=" + mc.options.keyShift.isDown() + " sprint=" + me.isSprinting());
		if (tick % 10 == 0) {
			zombies.recordChanged("you", String.format(Locale.ROOT, "%.2f %.2f %.2f yaw %.1f pitch %.1f hp %.1f/%.1f food %d ground %b",
					me.getX(), me.getY(), me.getZ(), me.getYRot(), me.getXRot(), me.getHealth(), me.getMaxHealth(),
					me.getFoodData().getFoodLevel(), me.onGround()));
		}
		if (tick % 20 == 0 && mc.level != null) {
			List<String> mobs = new ArrayList<>();
			List<String> players = new ArrayList<>();
			for (Entity e : mc.level.getEntities(me, new AABB(me.blockPosition()).inflate(RANGE))) {
				String at = String.format(Locale.ROOT, "%.1f,%.1f,%.1f", e.getX(), e.getY(), e.getZ());
				if (e instanceof Player p) {
					players.add(p.getGameProfile().name() + " " + at + " hp " + p.getHealth() + " " + stack(p.getMainHandItem()));
				} else if (e instanceof LivingEntity living) {
					mobs.add(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() + "#" + e.getId() + " " + at
							+ " hp " + living.getHealth() + (e.hasCustomName() ? " \"" + e.getCustomName().getString() + "\"" : ""));
				}
			}
			zombies.recordChanged("mobs", String.join(" | ", mobs));
			zombies.recordChanged("players", String.join(" | ", players));
		}
	}

	private static String stack(ItemStack s) {
		if (s.isEmpty()) {
			return "-";
		}
		String out = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath() + "×" + s.getCount() + " \"" + s.getHoverName().getString() + "\"";
		return s.isDamageableItem() ? out + " dmg " + s.getDamageValue() + "/" + s.getMaxDamage() : out;
	}

	private static String special(Object o) {
		return switch (o) {
			case ItemStack s -> s.isEmpty() ? "empty" : stack(s) + " " + s.getComponentsPatch();
			case Component c -> "\"" + c.getString() + "\"";
			case Holder<?> h -> h.unwrapKey().isPresent() ? h.getRegisteredName() : Describe.of(h.value(), SignalRecorder::special);
			case EntityType<?> t -> BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
			case SynchedEntityData.DataValue<?> v -> "#" + v.id() + "=" + Describe.of(v.value(), SignalRecorder::special);
			case ByteBuf b -> "<" + b.readableBytes() + " bytes>";
			default -> null;
		};
	}
}
