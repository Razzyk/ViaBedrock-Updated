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

package com.viaversion.viafabricplus.bedrock.injection.mixin.core.integration;

import com.viaversion.viafabricplus.ViaFabricPlus;
import com.viaversion.viafabricplus.bedrock.ViaFabricPlusBedrock;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.NetherNetAddressParser;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.NetherNetServerStatus;
import com.viaversion.viafabricplus.injection.access.core.IServerData;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerStatusPinger.class)
public abstract class MixinServerStatusPinger {

    @Inject(method = "pingServer", at = @At("HEAD"), cancellable = true)
    private void pingNetherNet(final ServerData data, final Runnable onPersistentDataChange, final Runnable onPongResponse,
                               final EventLoopGroupHolder eventLoopGroupHolder, final CallbackInfo ci) {
        final IServerData mixinServerData = (IServerData) data;
        final ProtocolVersion version = mixinServerData.viaFabricPlus$forcedVersion() != null && !mixinServerData.viaFabricPlus$passedDirectConnectScreen()
            ? mixinServerData.viaFabricPlus$forcedVersion()
            : ViaFabricPlus.api().targetVersion();
        if (!BedrockProtocolVersion.BEDROCK_LATEST.equals(version)) {
            return;
        }
        ci.cancel();
        data.playerList = List.of();
        mixinServerData.viaFabricPlus$setTranslatingVersion(BedrockProtocolVersion.BEDROCK_LATEST);
        if (NetherNetAddressParser.parse(data.ip) != null) {
            data.motd = Component.translatable("bedrock_nethernet.viafabricplus.status_unavailable");
            data.status = Component.empty();
            data.protocol = SharedConstants.getProtocolVersion();
            onPongResponse.run();
            return;
        }

        final ServerAddress address = ServerAddress.parseString(ViaFabricPlusBedrock.impl().settings().replaceDefaultPort(data.ip, version));
        data.motd = Component.translatable("multiplayer.status.pinging");
        final long start = System.nanoTime();
        final NetherNetServerStatus status;
        try {
            status = NetherNetServerStatus.query(address.getHost(), address.getPort());
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while pinging " + data.ip, exception);
        }
        data.ping = (System.nanoTime() - start) / 1_000_000L;
        if (status == null) {
            data.motd = Component.translatable("bedrock_nethernet.viafabricplus.status_unavailable");
            data.status = Component.empty();
            data.protocol = SharedConstants.getProtocolVersion();
            onPongResponse.run();
            return;
        }
        data.motd = Component.literal(status.name());
        data.version = Component.literal(status.version());
        data.protocol = status.protocol() == ProtocolConstants.BEDROCK_PROTOCOL_VERSION ? SharedConstants.getProtocolVersion() : status.protocol();
        data.players = new ServerStatus.Players(status.maxPlayers(), status.players(), List.of());
        data.status = ServerStatusPinger.formatPlayerCount(status.players(), status.maxPlayers());
        onPongResponse.run();
    }

}
