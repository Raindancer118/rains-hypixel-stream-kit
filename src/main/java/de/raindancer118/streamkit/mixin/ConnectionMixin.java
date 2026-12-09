package de.raindancer118.streamkit.mixin;

import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.mc.SignalRecorder;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The one place every received packet passes, on the network thread; feeds the game recording. */
@Mixin(Connection.class)
abstract class ConnectionMixin {
	@Inject(method = "genericsFtw", at = @At("HEAD"))
	private static void rainsstreamkit$record(Packet<?> packet, PacketListener listener, CallbackInfo ci) {
		StreamKit kit = StreamKit.get();
		if (kit != null) {
			SignalRecorder.packet(kit.zombies(), packet);
		}
	}
}
