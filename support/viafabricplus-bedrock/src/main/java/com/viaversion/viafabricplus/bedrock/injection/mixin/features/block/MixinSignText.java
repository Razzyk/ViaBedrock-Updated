/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.features.block;

import com.viaversion.viafabricplus.bedrock.injection.access.IBedrockSignText;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SignText.class)
public abstract class MixinSignText implements IBedrockSignText {
    @Unique
    private boolean viaFabricPlusBedrock$persistFormatting = true;
    @Unique
    private boolean viaFabricPlusBedrock$fullBright;

    @Override
    public boolean viaFabricPlusBedrock$persistFormatting() {
        return this.viaFabricPlusBedrock$persistFormatting;
    }

    @Override
    public boolean viaFabricPlusBedrock$fullBright() {
        return this.viaFabricPlusBedrock$fullBright;
    }

    @Override
    public void viaFabricPlusBedrock$readFlags(final ValueInput face) {
        this.viaFabricPlusBedrock$persistFormatting = face.getBooleanOr("viabedrock:persist_formatting", true);
        this.viaFabricPlusBedrock$fullBright = face.getBooleanOr("viabedrock:full_bright", false);
    }
}
