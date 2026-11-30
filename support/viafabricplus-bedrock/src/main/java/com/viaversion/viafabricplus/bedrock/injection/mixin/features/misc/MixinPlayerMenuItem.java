/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.misc;

import com.mojang.authlib.GameProfile;
import com.viaversion.viafabricplus.bedrock.features.global.BedrockPlayerNames;
import net.minecraft.client.gui.spectator.PlayerMenuItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerMenuItem.class)
public abstract class MixinPlayerMenuItem {

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/mojang/authlib/GameProfile;name()Ljava/lang/String;", remap = false))
    private String showBedrockName(final GameProfile profile) {
        return BedrockPlayerNames.visibleName(profile);
    }

}
