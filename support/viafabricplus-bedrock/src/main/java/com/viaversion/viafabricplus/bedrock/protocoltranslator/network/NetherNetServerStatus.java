/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.protocoltranslator.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.raphimc.viabedrock.netty.nethernet.BedrockHttpSignaling;

/** Queries an HTTP NetherNet server's /v1/join capability endpoint (HTTPS-first, plaintext HTTP fallback on non-cert SSL errors). */
public record NetherNetServerStatus(String name, String version, int protocol, int players, int maxPlayers) {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    public static CompletableFuture<HttpResponse<String>> requestJoinInfo(final String host, final int port, final Duration timeout) {
        return BedrockHttpSignaling.requestJoinInfo(InetSocketAddress.createUnresolved(host, port), timeout);
    }

    public static NetherNetServerStatus query(final String host, final int port) throws IOException, InterruptedException {
        final CompletableFuture<HttpResponse<String>> request = requestJoinInfo(host, port, TIMEOUT);
        final HttpResponse<String> response;
        try {
            response = request.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (final ExecutionException exception) {
            throw new IOException("NetherNet status request failed", exception.getCause());
        } catch (final TimeoutException exception) {
            request.cancel(true);
            throw new IOException("NetherNet status request timed out", exception);
        } catch (final InterruptedException exception) {
            request.cancel(true);
            throw exception;
        }
        if (response.statusCode() / 100 != 2) {
            throw new IOException("NetherNet status request failed with HTTP " + response.statusCode());
        }
        if (response.body().isBlank()) {
            return null; // Reachable Bedrock server without optional status metadata.
        }
        try {
            final JsonObject info = JsonParser.parseString(response.body()).getAsJsonObject();
            return new NetherNetServerStatus(
                info.get("name").getAsString(),
                info.get("version").getAsString(),
                info.get("protocol").getAsInt(),
                info.get("players").getAsInt(),
                info.get("maxPlayers").getAsInt()
            );
        } catch (final Exception exception) {
            throw new IOException("Invalid NetherNet status response", exception);
        }
    }

}
