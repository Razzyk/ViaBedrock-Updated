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

import com.viaversion.viafabricplus.bedrock.features.visuals.BedrockVisuals;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.raphimc.viabedrock.api.resourcepack.definition.FogDefinitions.FogDistance;
import net.raphimc.viabedrock.protocol.storage.ClientVisualsStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public abstract class MixinFogRenderer {

    @Inject(method = "setupFog", at = @At("RETURN"))
    private void applyBedrockFog(final Camera camera, final int chunks, final DeltaTracker deltaTracker, final float darkenWorld,
                                 final ClientLevel level, final CallbackInfoReturnable<FogData> cir) {
        final ClientVisualsStorage visuals = BedrockVisuals.current();
        if (visuals == null) {
            return;
        }
        final String medium = switch (camera.getFluidInCamera()) {
            case NONE -> "air";
            case WATER -> "water";
            case LAVA -> "lava";
            default -> null;
        };
        final FogDistance fog = medium != null ? visuals.fog(medium) : null;
        if (fog == null) {
            return;
        }
        final FogData data = cir.getReturnValue();
        if (data == null) {
            return;
        }
        final float scale = fog.relative() ? chunks * 16F : 1F;
        if (Float.isFinite(fog.start()) && Float.isFinite(fog.end()) && fog.end() >= fog.start()) {
            data.environmentalStart = fog.start() * scale;
            data.environmentalEnd = fog.end() * scale;
        }
        if (fog.color() != null && data.color != null) {
            final int rgb = fog.color();
            data.color.set(((rgb >> 16) & 255) / 255F, ((rgb >> 8) & 255) / 255F, (rgb & 255) / 255F, data.color.w());
        }
    }

}
