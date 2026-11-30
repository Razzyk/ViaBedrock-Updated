/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2021-2026 the original authors
 *                         - Florian Reuth <git@florianreuth.de>
 *                         - RK_01/RaphiMC
 * Copyright (C) 2023-2026 ViaVersion and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.viaversion.viafabricplus.bedrock.injection.mixin.features.misc;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.BedrockConnectionUtil;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public abstract class MixinBedrockMining {

    @Shadow
    @Final
    private ClientPacketListener connection;

    @Shadow
    private BlockPos destroyBlockPos;

    @Shadow
    private boolean isDestroying;

    @Shadow
    private GameType localPlayerMode;

    @ModifyReturnValue(method = "sameDestroyTarget", at = @At("RETURN"))
    private boolean viaFabricPlusBedrock$retainActiveSurvivalTarget(final boolean sameTarget, final BlockPos position) {
        if (!BedrockConnectionUtil.isBedrockConnection()) {
            return sameTarget;
        }
        return this.isDestroying && (sameTarget || (this.localPlayerMode == GameType.SURVIVAL && this.destroyBlockPos.equals(position)));
    }

    @ModifyConstant(method = "continueDestroyBlock", constant = @Constant(floatValue = 1.0F, ordinal = 3))
    private float viaFabricPlusBedrock$nativeCompletionThreshold(final float javaThreshold) {
        return BedrockConnectionUtil.isBedrockConnection() ? 0.99999F : javaThreshold;
    }

    @Inject(method = "startDestroyBlock", at = @At("RETURN"))
    private void viaFabricPlusBedrock$forwardSurvivalInstantBreak(final BlockPos position, final Direction direction,
                                                                 final CallbackInfoReturnable<Boolean> cir) {
        if (!BedrockConnectionUtil.isBedrockConnection() || !cir.getReturnValueZ() || this.localPlayerMode != GameType.SURVIVAL) {
            return;
        }
        // Java destroys >=1.0F-rate Survival targets inside startDestroyBlock without sending STOP_DESTROY_BLOCK.
        if (this.connection != null && (!this.isDestroying || !this.destroyBlockPos.equals(position))) {
            this.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, position, direction));
        }
    }

}
