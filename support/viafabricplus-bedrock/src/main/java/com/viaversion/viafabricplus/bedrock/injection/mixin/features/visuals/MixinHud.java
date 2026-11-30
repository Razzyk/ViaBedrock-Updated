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

package com.viaversion.viafabricplus.bedrock.injection.mixin.features.visuals;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.viaversion.viafabricplus.bedrock.features.visuals.BedrockVisuals;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.contextualbar.ContextualBar;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.HudElement;
import net.raphimc.viabedrock.protocol.storage.ClientVisualsStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class MixinHud {

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void hideCrosshair(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.Crosshair)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void hideEffects(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.StatusEffects)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractItemHotbar", at = @At("HEAD"), cancellable = true)
    private void hideItemHotbar(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.HotBar)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void hideSelectedItemName(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.ItemText)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractArmor", at = @At("HEAD"), cancellable = true)
    private static void hideArmor(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.Armor)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractHearts", at = @At("HEAD"), cancellable = true)
    private void hideHearts(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.Health)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractAirBubbles", at = @At("HEAD"), cancellable = true)
    private void hideAirBubbles(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.AirBubbles)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractFood", at = @At("HEAD"), cancellable = true)
    private void hideFood(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.Hunger)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractVehicleHealth", at = @At("HEAD"), cancellable = true)
    private void hideVehicleHealth(final CallbackInfo ci) {
        if (!BedrockVisuals.isVisible(HudElement.HorseHealth)) {
            ci.cancel();
        }
    }

    @WrapWithCondition(method = "extractHotbarAndDecorations", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
    private boolean showProgressBackground(final ContextualBar bar, final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
        return BedrockVisuals.isVisible(HudElement.ProgressBar);
    }

    @WrapWithCondition(method = "extractHotbarAndDecorations", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V"))
    private boolean showProgress(final ContextualBar bar, final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
        return BedrockVisuals.isVisible(HudElement.ProgressBar);
    }

    @WrapWithCondition(method = "extractHotbarAndDecorations", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/contextualbar/ContextualBar;extractExperienceLevel(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;I)V"))
    private boolean showExperienceLevel(final GuiGraphicsExtractor graphics, final Font font, final int level) {
        return BedrockVisuals.isVisible(HudElement.ProgressBar);
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void renderBedrockCameraFade(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker, final CallbackInfo ci) {
        final ClientVisualsStorage visuals = BedrockVisuals.current();
        if (visuals == null) {
            return;
        }
        final ClientVisualsStorage.CameraFade fade = visuals.cameraFade();
        if (fade == null) {
            return;
        }
        final float alpha = fade.alpha(System.nanoTime());
        if (alpha <= 0.001F) {
            return;
        }
        final int a = Math.min(255, Math.max(0, Math.round(alpha * 255F)));
        final int r = Math.min(255, Math.max(0, Math.round(fade.red() * 255F)));
        final int g = Math.min(255, Math.max(0, Math.round(fade.green() * 255F)));
        final int b = Math.min(255, Math.max(0, Math.round(fade.blue() * 255F)));
        final int argb = (a << 24) | (r << 16) | (g << 8) | b;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), argb);
    }

}
