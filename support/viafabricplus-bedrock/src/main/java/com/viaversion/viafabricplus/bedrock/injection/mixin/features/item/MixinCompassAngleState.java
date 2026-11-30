/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.item;

import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.BedrockConnectionUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.CompassAngleState;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.LodestoneTracker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A native lodestone compass without a usable target in the holder's dimension holds its needle still at atlas frame 0,
 * where Java spins it. Java's compass model shows compass_00, the same downward needle, for the value 0.5.
 */
@Mixin(CompassAngleState.class)
public abstract class MixinCompassAngleState {
    @Unique private static final float NATIVE_DEFAULT_FRAME = 0.5F;
    @Shadow @Final private CompassAngleState.CompassTarget compassTarget;

    @Inject(method = "calculate", at = @At("HEAD"), cancellable = true)
    private void holdNativeLodestoneNeedle(final ItemStack stack, final ClientLevel level, final int seed, final ItemOwner owner,
                                           final CallbackInfoReturnable<Float> cir) {
        if (this.compassTarget != CompassAngleState.CompassTarget.LODESTONE || level == null || !BedrockConnectionUtil.isBedrockConnection()) {
            return;
        }
        final LodestoneTracker tracker = stack.get(DataComponents.LODESTONE_TRACKER);
        if (tracker == null) {
            return;
        }
        final GlobalPos target = tracker.target().orElse(null);
        if (target == null || !target.dimension().equals(level.dimension())) {
            cir.setReturnValue(NATIVE_DEFAULT_FRAME);
        }
    }
}
