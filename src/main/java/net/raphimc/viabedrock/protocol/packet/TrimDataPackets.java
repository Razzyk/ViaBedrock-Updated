/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.protocol.packet;

import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.storage.TrimDataStorage;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.List;

public final class TrimDataPackets {

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientboundTransition(ClientboundBedrockPackets.TRIM_DATA,
            State.CONFIGURATION, (PacketHandler) TrimDataPackets::read,
            State.PLAY, (PacketHandler) TrimDataPackets::read
        );
    }

    /** Protocol 2225 sends the pattern list before the material list; every field is a hashed or plain string. */
    private static void read(final PacketWrapper wrapper) {
        wrapper.cancel();
        final int patternCount = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        if (patternCount < 0 || patternCount > 4096) {
            return;
        }
        final List<TrimDataStorage.Pattern> patterns = new ArrayList<>();
        for (int i = 0; i < patternCount; i++) {
            final String itemName = wrapper.read(BedrockTypes.STRING);
            patterns.add(new TrimDataStorage.Pattern(itemName, wrapper.read(BedrockTypes.STRING)));
        }
        final int materialCount = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT);
        if (materialCount < 0 || materialCount > 4096) {
            return;
        }
        final List<TrimDataStorage.Material> materials = new ArrayList<>();
        for (int i = 0; i < materialCount; i++) {
            final String materialId = wrapper.read(BedrockTypes.STRING);
            final String color = wrapper.read(BedrockTypes.STRING);
            materials.add(new TrimDataStorage.Material(materialId, color, wrapper.read(BedrockTypes.STRING)));
        }
        wrapper.user().put(new TrimDataStorage(patterns, materials));
    }

    private TrimDataPackets() {
    }

}
