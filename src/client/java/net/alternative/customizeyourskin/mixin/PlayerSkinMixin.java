package net.alternative.customizeyourskin.mixin;

import net.alternative.customizeyourskin.CustomizeYourSkinClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
abstract class PlayerSkinMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void customizeyourskin$apply(CallbackInfoReturnable<PlayerSkin> result) {
        if ((Object) this == Minecraft.getInstance().player) {
            result.setReturnValue(CustomizeYourSkinClient.applySkin(result.getReturnValue()));
        }
    }
}
