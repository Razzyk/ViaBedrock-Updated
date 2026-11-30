/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2026 ViaVersion and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.viaversion.viafabricplus.bedrock.protocoltranslator.network;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Checks for the HTTP NetherNet capability endpoint that native clients query before they join a server. */
public final class NetherNetHttpProbe {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private NetherNetHttpProbe() {
    }

    public static boolean accepts(final String host, final int port) {
        final CompletableFuture<HttpResponse<String>> request = NetherNetServerStatus.requestJoinInfo(host, port, TIMEOUT);
        try {
            return request.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).statusCode() / 100 == 2;
        } catch (final ExecutionException | TimeoutException | IllegalArgumentException ignored) {
            request.cancel(true);
            return false;
        } catch (final InterruptedException ignored) {
            request.cancel(true);
            Thread.currentThread().interrupt();
            return false;
        }
    }

}
