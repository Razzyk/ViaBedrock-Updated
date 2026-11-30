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

package com.viaversion.viafabricplus.bedrock.features.visuals;

import com.viaversion.viafabricplus.injection.access.core.IConnection;
import com.viaversion.viaversion.api.connection.UserConnection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.HudElement;
import net.raphimc.viabedrock.protocol.storage.ClientVisualsStorage;

public final class BedrockVisuals {

    public static ClientVisualsStorage current() {
        final ClientPacketListener listener = Minecraft.getInstance().getConnection();
        if (listener == null) {
            return null;
        }
        final Connection connection = listener.getConnection();
        if (connection == null) {
            return null;
        }
        final UserConnection user = ((IConnection) connection).viaFabricPlus$getUserConnection();
        return user == null ? null : user.get(ClientVisualsStorage.class);
    }

    public static boolean isVisible(final HudElement element) {
        final ClientVisualsStorage visuals = current();
        return visuals == null || !visuals.isHudHidden(element);
    }

    private BedrockVisuals() {
    }

}
