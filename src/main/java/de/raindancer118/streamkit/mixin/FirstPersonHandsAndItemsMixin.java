package de.raindancer118.streamkit.mixin;

import de.raindancer118.streamkit.mc.Guns;
import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every shot and reload changes the gun's count or damage, which vanilla answers by lowering the item and
 * raising it again. A gun that only changed its ammo stays in the hand; the recoil is drawn instead.
 */
@Mixin(FirstPersonHandsAndItems.class)
abstract class FirstPersonHandsAndItemsMixin {
	@Inject(method = "shouldInstantlyReplaceVisibleItem", at = @At("HEAD"), cancellable = true)
	private void rainsstreamkit$keepGun(ItemStack visible, ItemStack held, LocalPlayer player, CallbackInfoReturnable<Boolean> cir) {
		if (visible.getItem() == held.getItem() && Guns.model(held) != null) {
			cir.setReturnValue(true);
		}
	}
}
