/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.block;

import com.viaversion.viafabricplus.bedrock.block.BedrockMovingPistonBlockEntity;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.BedrockConnectionUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PistonMovingBlockEntity.class)
public abstract class MixinBedrockPistonMovingBlockEntity {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private static void awaitNativeMovingBlockData(final Level level, final BlockPos position, final BlockState state,
                                                   final PistonMovingBlockEntity piston, final CallbackInfo ci) {
        if (piston instanceof BedrockMovingPistonBlockEntity nativePiston && nativePiston.awaitingData()) {
            ci.cancel();
        }
    }

    @Inject(method = {"moveCollidedEntities", "moveStuckEntities"}, at = @At("HEAD"), cancellable = true)
    private static void keepNativeActorMotion(final Level level, final BlockPos position, final float progress,
                                              final PistonMovingBlockEntity piston, final CallbackInfo ci) {
        if (level.isClientSide() && BedrockConnectionUtil.isBedrockConnection()) {
            ci.cancel();
        }
    }
}
