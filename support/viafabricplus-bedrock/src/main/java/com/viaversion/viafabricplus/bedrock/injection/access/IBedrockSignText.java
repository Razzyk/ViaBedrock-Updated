/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.access;

import net.minecraft.world.level.storage.ValueInput;

/** Bedrock sign face flags that Java sign text cannot express. ViaBedrock adds them to the face's NBT. */
public interface IBedrockSignText {

    boolean viaFabricPlusBedrock$persistFormatting();

    boolean viaFabricPlusBedrock$fullBright();

    void viaFabricPlusBedrock$readFlags(ValueInput face);

}
