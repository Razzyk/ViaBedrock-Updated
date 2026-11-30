/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.features.global;

import com.mojang.authlib.GameProfile;
import com.viaversion.viafabricplus.ViaFabricPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.PlayerTeam;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;

public final class BedrockPlayerNames {

    private static final String TEAM_PREFIX = "vb_";

    private BedrockPlayerNames() {
    }

    public static String visibleName(final GameProfile profile) {
        final ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null || !ViaFabricPlus.api().targetVersion().equals(BedrockProtocolVersion.BEDROCK_LATEST)) {
            return profile.name();
        }
        return visibleName(connection.getPlayerInfo(profile.id()), profile.name());
    }

    static String visibleName(final PlayerInfo info, final String profileName) {
        final PlayerTeam team = info == null ? null : info.getTeam();
        if (team == null || !team.getName().startsWith(TEAM_PREFIX)) {
            return profileName;
        }
        final String name = team.getPlayerPrefix().getString();
        return name.isEmpty() ? profileName : name;
    }

}
