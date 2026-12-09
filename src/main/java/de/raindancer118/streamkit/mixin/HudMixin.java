package de.raindancer118.streamkit.mixin;

import de.raindancer118.streamkit.StreamKit;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Titles and the action bar, whichever packet or chat type Hypixel (through ViaVersion) used. */
@Mixin(Hud.class)
abstract class HudMixin {
	@Inject(method = "setTitle", at = @At("HEAD"))
	private void rainsstreamkit$title(Component title, CallbackInfo ci) {
		StreamKit kit = StreamKit.get();
		if (kit != null && title != null) {
			kit.title(title);
		}
	}

	@Inject(method = "setSubtitle", at = @At("HEAD"))
	private void rainsstreamkit$subtitle(Component subtitle, CallbackInfo ci) {
		StreamKit kit = StreamKit.get();
		if (kit != null && subtitle != null) {
			kit.subtitle(subtitle);
		}
	}

	@Inject(method = "setOverlayMessage", at = @At("HEAD"))
	private void rainsstreamkit$actionBar(Component message, boolean animate, CallbackInfo ci) {
		StreamKit kit = StreamKit.get();
		if (kit != null && message != null) {
			kit.actionBar(message);
		}
	}
}
