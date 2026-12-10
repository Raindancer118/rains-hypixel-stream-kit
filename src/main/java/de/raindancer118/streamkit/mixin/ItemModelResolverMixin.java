package de.raindancer118.streamkit.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import de.raindancer118.streamkit.mc.Guns;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Draws a Zombies gun's 3D model where the game would draw its hoe or shovel. */
@Mixin(ItemModelResolver.class)
abstract class ItemModelResolverMixin {
	@ModifyExpressionValue(method = "appendItemLayers", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;", ordinal = 0))
	private Object rainsstreamkit$gun(Object model, @Local(argsOnly = true) ItemStack stack,
			@Local(argsOnly = true) ItemOwner owner, @Local(argsOnly = true) ItemDisplayContext context) {
		Identifier gun = Guns.model(stack, owner, context);
		return gun == null ? model : gun;
	}
}
