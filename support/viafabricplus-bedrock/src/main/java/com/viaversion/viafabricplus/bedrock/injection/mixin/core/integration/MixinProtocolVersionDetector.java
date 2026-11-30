/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.injection.mixin.core.integration;

import com.viaversion.viafabricplus.bedrock.injection.access.IServerAddress;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.NetherNetAddressParser;
import com.viaversion.viafabricplus.bedrock.protocoltranslator.network.NetherNetHttpProbe;
import com.viaversion.viafabricplus.protocoltranslator.util.ProtocolVersionDetector;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import java.net.InetSocketAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.raphimc.viabedrock.api.BedrockProtocolVersion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ProtocolVersionDetector.class, remap = false)
public abstract class MixinProtocolVersionDetector {

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private static void detectBedrock(final ServerAddress serverAddress, final InetSocketAddress socketAddress,
                                      final ProtocolVersion clientVersion, final CallbackInfoReturnable<ProtocolVersion> cir) {
        if (((IServerAddress) (Object) serverAddress).viaFabricPlusBedrock$getNetherNetAddress() != null
            || NetherNetAddressParser.parse(serverAddress.getHost()) != null
            || NetherNetHttpProbe.accepts(serverAddress.getHost(), serverAddress.getPort())) {
            cir.setReturnValue(BedrockProtocolVersion.BEDROCK_LATEST);
        }
    }

}
