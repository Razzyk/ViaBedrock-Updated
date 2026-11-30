/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.misc;

import com.mojang.authlib.GameProfile;
import com.viaversion.viafabricplus.bedrock.features.global.BedrockPlayerNames;
import net.minecraft.client.gui.screens.social.SocialInteractionsPlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SocialInteractionsPlayerList.class)
public abstract class MixinSocialInteractionsPlayerList {

    @Redirect(method = {"makePlayerEntry", "addPlayer", "lambda$updatePlayersFromChatLog$1"},
        at = @At(value = "INVOKE", target = "Lcom/mojang/authlib/GameProfile;name()Ljava/lang/String;", remap = false))
    private String showBedrockName(final GameProfile profile) {
        return BedrockPlayerNames.visibleName(profile);
    }

}
