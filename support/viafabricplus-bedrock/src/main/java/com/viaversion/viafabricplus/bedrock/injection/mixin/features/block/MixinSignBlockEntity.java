/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.block;

import com.viaversion.viafabricplus.bedrock.injection.access.IBedrockSignText;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the Bedrock face flags that the Java sign text codec drops. */
@Mixin(SignBlockEntity.class)
public abstract class MixinSignBlockEntity {
    @Shadow
    private SignText frontText;
    @Shadow
    private SignText backText;

    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void readBedrockFaceFlags(final ValueInput input, final CallbackInfo ci) {
        viaFabricPlusBedrock$readFlags(input, "front_text", this.frontText);
        viaFabricPlusBedrock$readFlags(input, "back_text", this.backText);
    }

    @Unique
    private static void viaFabricPlusBedrock$readFlags(final ValueInput input, final String key, final SignText text) {
        if (text != SignText.EMPTY) {
            input.child(key).ifPresent(((IBedrockSignText) text)::viaFabricPlusBedrock$readFlags);
        }
    }
}
