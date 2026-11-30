/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.viaversion.viafabricplus.bedrock.injection.access.IBedrockSignText;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.BedrockConnectionUtil;
import com.viaversion.viafabricplus.bedrock.render.BedrockSignText;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.HangingSignRenderState;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractSignRenderer.class)
public abstract class MixinAbstractSignRenderer {
    @Shadow
    @Final
    private Font font;

    @WrapOperation(method = "submitSignText", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/block/entity/SignText;getRenderMessages(ZLjava/util/function/Function;)[Lnet/minecraft/util/FormattedCharSequence;"),
        require = 1, allow = 1)
    private FormattedCharSequence[] wrapBedrockRows(final SignText text, final boolean filtered,
                                                    final Function<Component, FormattedCharSequence> prepare,
                                                    final Operation<FormattedCharSequence[]> original,
                                                    @Local(argsOnly = true) final SignRenderState state) {
        if (!BedrockConnectionUtil.isBedrockConnection()) {
            return original.call(text, filtered, prepare);
        }
        final int width = state instanceof HangingSignRenderState ? BedrockSignText.HANGING_WIDTH : BedrockSignText.STANDING_WIDTH;
        final boolean persistFormatting = ((IBedrockSignText) text).viaFabricPlusBedrock$persistFormatting();
        return original.call(text, filtered, BedrockSignText.rows(this.font, text.getMessages(filtered), width, persistFormatting));
    }

    @WrapOperation(method = "submitSignText", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitText(Lcom/mojang/blaze3d/vertex/PoseStack;FFLnet/minecraft/util/FormattedCharSequence;ZLnet/minecraft/client/gui/Font$DisplayMode;IIII)V"),
        require = 1, allow = 1)
    private void lightFullBrightBedrockText(final SubmitNodeCollector collector, final PoseStack poseStack, final float x, final float y,
                                            final FormattedCharSequence line, final boolean shadow, final Font.DisplayMode mode,
                                            final int light, final int color, final int background, final int outline,
                                            final Operation<Void> original, @Local(argsOnly = true) final SignText text) {
        final boolean fullBright = BedrockConnectionUtil.isBedrockConnection() && ((IBedrockSignText) text).viaFabricPlusBedrock$fullBright();
        original.call(collector, poseStack, x, y, line, shadow, mode, fullBright ? LightCoordsUtil.FULL_BRIGHT : light, color, background, outline);
    }
}
