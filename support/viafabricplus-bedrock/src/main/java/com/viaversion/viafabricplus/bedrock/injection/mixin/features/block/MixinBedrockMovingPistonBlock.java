/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.block;

import com.viaversion.viafabricplus.bedrock.block.BedrockMovingPistonBlockEntity;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.BedrockConnectionUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MovingPistonBlock.class)
public abstract class MixinBedrockMovingPistonBlock {
    @Inject(method = "newBlockEntity", at = @At("RETURN"), cancellable = true)
    private void createNativeMovingBlock(final BlockPos position, final BlockState state,
                                        final CallbackInfoReturnable<BlockEntity> cir) {
        if (cir.getReturnValue() == null && BedrockConnectionUtil.isBedrockConnection()) {
            cir.setReturnValue(new BedrockMovingPistonBlockEntity(position, state));
        }
    }
}
