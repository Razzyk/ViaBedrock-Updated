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

package com.viaversion.viafabricplus.bedrock.injection.mixin.features.misc;

import com.google.common.hash.HashCode;
import com.google.common.hash.HashFunction;
import com.google.common.hash.Hashing;
import java.io.IOException;
import java.net.Proxy;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import net.minecraft.util.HttpUtil;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.http.ResourcePackHttpServer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HttpUtil.class)
public abstract class MixinHttpUtil {

    /**
     * Materializes packs served by ViaBedrock's local HTTP server directly into Minecraft's pack cache directory
     * without opening a loopback HTTP socket, avoiding anti-SSRF local-address blocks such as ExploitPreventer.
     */
    @Inject(method = "downloadFile", at = @At("HEAD"), cancellable = true)
    private static void viaFabricPlusBedrock$materializeLocalViaBedrockPack(
        final Path destinationDirectory,
        final URL url,
        final Map<String, String> headers,
        final HashFunction hashFunction,
        final @Nullable HashCode expectedHash,
        final int maxBytes,
        final Proxy proxy,
        final HttpUtil.DownloadProgressListener listener,
        final CallbackInfoReturnable<Path> cir
    ) {
        final ResourcePackHttpServer server = ViaBedrock.getResourcePackServer();
        if (server == null || url == null || destinationDirectory == null) {
            return;
        }
        if (expectedHash != null && hashFunction != null && !Hashing.sha1().equals(hashFunction)) {
            return;
        }

        final String expectedSha1 = expectedHash != null ? expectedHash.toString() : null;
        final Optional<Path> materialized;
        try {
            materialized = server.materializeLocalPack(url, destinationDirectory, expectedSha1, maxBytes);
        } catch (final IOException e) {
            if (listener != null) {
                listener.requestStart();
                listener.requestFinished(false);
            }
            throw new IllegalStateException("Failed to download file " + url, e);
        }
        if (materialized.isEmpty()) {
            return;
        }

        final Path path = materialized.get();
        if (listener != null) {
            listener.requestStart();
            try {
                final long size = Files.size(path);
                listener.downloadStart(OptionalLong.of(size));
                listener.downloadedBytes(size);
                listener.requestFinished(true);
            } catch (final IOException e) {
                listener.requestFinished(false);
                throw new IllegalStateException("Failed to download file " + url, e);
            }
        }
        cir.setReturnValue(path);
    }

}
