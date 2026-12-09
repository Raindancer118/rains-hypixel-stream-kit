package de.raindancer118.streamkit.mixin;

import de.raindancer118.streamkit.StreamKit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives every gun its own shot and reload sound instead of Hypixel's shared one. */
@Mixin(ClientPacketListener.class)
abstract class SoundPacketMixin {
	@Inject(method = "handleSoundEvent", at = @At("HEAD"), cancellable = true)
	private void rainsstreamkit$gunSound(ClientboundSoundPacket packet, CallbackInfo ci) {
		// the first call comes on the network thread and only hands the packet over to the client thread
		if (!Minecraft.getInstance().isSameThread()) {
			return;
		}
		StreamKit kit = StreamKit.get();
		if (kit != null && kit.gunSound(packet)) {
			ci.cancel();
		}
	}
}
