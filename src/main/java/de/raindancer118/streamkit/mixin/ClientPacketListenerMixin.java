package de.raindancer118.streamkit.mixin;

import de.raindancer118.streamkit.StreamKit;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Which mobs got hurt. After {@code ensureRunningOnSameThread}, because the handler is first entered
 * on the network thread and only re-run on the client thread past that call.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	private static final String ON_CLIENT_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

	@Inject(method = "handleHurtAnimation", at = @At(value = "INVOKE", target = ON_CLIENT_THREAD, shift = At.Shift.AFTER))
	private void rainsstreamkit$hurt(ClientboundHurtAnimationPacket packet, CallbackInfo ci) {
		StreamKit kit = StreamKit.get();
		if (kit != null) {
			kit.hurt(packet.id());
		}
	}

	@Inject(method = "handleDamageEvent", at = @At(value = "INVOKE", target = ON_CLIENT_THREAD, shift = At.Shift.AFTER))
	private void rainsstreamkit$damage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
		StreamKit kit = StreamKit.get();
		if (kit != null) {
			kit.hurt(packet.entityId());
		}
	}
}
