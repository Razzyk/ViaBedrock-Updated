/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2026 RK_01/RaphiMC and contributors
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
package net.raphimc.viabedrock.protocol.packet;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.StorableObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandler;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_21_7to1_21_9.packet.ServerboundConfigurationPackets1_21_9;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundConfigurationPackets26_3;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.http.ConvertedResourcePackCache;
import net.raphimc.viabedrock.api.util.TextUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ResourcePackResponse;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ResourcePackAction;
import net.raphimc.viabedrock.protocol.model.Experiment;
import net.raphimc.viabedrock.protocol.model.BlockProperties;
import net.raphimc.viabedrock.protocol.provider.ResourcePackProvider;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.ServerBlockResourceRewriter;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackDownloadTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackLoadStateTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class ResourcePackPackets {

    private static final long CHUNK_RETRY_DELAY_MS = 3_000L;
    private static final int MAX_CHUNK_RETRIES = 5;

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientboundTransition(ClientboundBedrockPackets.RESOURCE_PACKS_INFO,
            State.CONFIGURATION, (PacketHandler) ResourcePackPackets::handlePacksInfo,
            State.PLAY, (PacketHandler) PacketWrapper::cancel
        );
        protocol.registerClientboundTransition(ClientboundBedrockPackets.RESOURCE_PACK_STACK,
            State.CONFIGURATION, (PacketHandler) ResourcePackPackets::handlePackStack,
            State.PLAY, (PacketHandler) PacketWrapper::cancel
        );
        protocol.registerClientboundTransition(ClientboundBedrockPackets.RESOURCE_PACK_DATA_INFO,
            State.CONFIGURATION, (PacketHandler) ResourcePackPackets::handlePackDataInfo,
            State.PLAY, (PacketHandler) PacketWrapper::cancel
        );
        protocol.registerClientboundTransition(ClientboundBedrockPackets.RESOURCE_PACK_CHUNK_DATA,
            State.CONFIGURATION, (PacketHandler) ResourcePackPackets::handlePackChunkData,
            State.PLAY, (PacketHandler) PacketWrapper::cancel
        );
        registerJavaResponse(protocol);
    }

    private static void handlePacksInfo(final PacketWrapper wrapper) {
        wrapper.cancel();
        if (wrapper.user().has(ResourcePackLoadStateTracker.class) || wrapper.user().has(ResourcePackStorage.class)) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received RESOURCE_PACKS_INFO after resource pack negotiation was already started/finished");
            return;
        }
        wrapper.read(Types.BOOLEAN); // resource pack required
        wrapper.read(Types.BOOLEAN); // has addon packs
        wrapper.read(Types.BOOLEAN); // has scripts
        wrapper.read(Types.BOOLEAN); // force disable vibrant visuals
        wrapper.read(BedrockTypes.UUID); // world template uuid
        wrapper.read(BedrockTypes.STRING); // world template version
        final ResourcePackLoadStateTracker.Info[] infos = new ResourcePackLoadStateTracker.Info[wrapper.read(BedrockTypes.UNSIGNED_VAR_INT)]; // resource packs size
        for (int i = 0; i < infos.length; i++) {
            final UUID id = wrapper.read(BedrockTypes.UUID); // pack id
            final String version = wrapper.read(BedrockTypes.STRING); // pack version
            wrapper.read(BedrockTypes.UNSIGNED_LONG_LE); // pack size
            final byte[] contentKey = wrapper.read(BedrockTypes.BYTE_ARRAY); // content key
            final String subpack = wrapper.read(BedrockTypes.STRING); // subpack name
            final String contentId = wrapper.read(BedrockTypes.STRING); // content identity
            wrapper.read(Types.BOOLEAN); // has scripts
            wrapper.read(Types.BOOLEAN); // is addon pack
            wrapper.read(Types.BOOLEAN); // is ray tracing capable
            URL cdnUrl = null;
            final String cdnUrlString = wrapper.read(BedrockTypes.STRING); // cdn url
            if (!cdnUrlString.isEmpty()) {
                try {
                    cdnUrl = new URL(cdnUrlString);
                } catch (final MalformedURLException e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Ignoring malformed CDN URL for pack " + id + "_" + version + ": " + cdnUrlString);
                }
            }
            infos[i] = new ResourcePackLoadStateTracker.Info(new ResourcePack.Key(id, version), contentKey, contentId, cdnUrl, subpack);
        }
        final UserConnection user = wrapper.user();
        final ResourcePackLoadStateTracker loadStateTracker = new ResourcePackLoadStateTracker(user, infos);
        user.put(loadStateTracker);

        if (infos.length > 0 && shouldTranslate(user)) {
            loadStateTracker.loadRequestedResourcePacks().whenCompleteAsync((result, error) -> {
                final ResourcePackDownloadTracker downloadTracker = user.get(ResourcePackDownloadTracker.class);
                if (downloadTracker != null) {
                    downloadTracker.clear();
                }
                if (user.getChannel() == null || !user.getChannel().isActive() || user.get(ResourcePackLoadStateTracker.class) != loadStateTracker || loadStateTracker.hasReceivedStack()) {
                    return;
                }
                if (error != null) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to load server resource packs", error);
                }
                sendBedrockResponse(user, ResourcePackResponse.DownloadingFinished, "downloadingfinished");
            }, user.getChannel().eventLoop());
        } else {
            sendBedrockResponse(user, ResourcePackResponse.DownloadingFinished, "downloadingfinished");
        }
    }

    private static void handlePackStack(final PacketWrapper wrapper) {
        wrapper.cancel();
        final UserConnection user = wrapper.user();
        final ResourcePackLoadStateTracker loadStateTracker = user.get(ResourcePackLoadStateTracker.class);
        final ResourcePackDownloadTracker downloadTracker = user.get(ResourcePackDownloadTracker.class);
        if (downloadTracker != null) {
            downloadTracker.clear();
        }
        if (loadStateTracker == null) {
            sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
            return;
        }

        wrapper.read(Types.BOOLEAN); // resource pack required
        final int packCount = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // resource packs size
        final List<ResourcePack.Key> keys = new ArrayList<>(packCount);
        final List<String> subpacks = new ArrayList<>(packCount);
        for (int i = 0; i < packCount; i++) {
            final String rawId = wrapper.read(BedrockTypes.STRING); // id
            final String version = wrapper.read(BedrockTypes.STRING); // version
            final String subpackName = wrapper.read(BedrockTypes.STRING); // subpack name
            final UUID id = parseUuid(rawId);
            if (id == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Ignoring invalid resource pack stack UUID: " + rawId);
                continue;
            }
            keys.add(new ResourcePack.Key(id, version));
            subpacks.add(subpackName);
        }
        wrapper.read(BedrockTypes.STRING); // base game version
        final Experiment[] experiments = wrapper.read(BedrockTypes.EXPERIMENT_ARRAY); // experiments
        wrapper.read(Types.BOOLEAN); // experiments previously toggled
        wrapper.read(Types.BOOLEAN); // include editor packs
        for (Experiment experiment : experiments) {
            if (experiment.enabled()) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "This server uses an experimental resource pack: " + experiment.name());
            }
        }

        if (!loadStateTracker.markStackReceived()) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received duplicate RESOURCE_PACK_STACK");
            return;
        }
        final CompletableFuture<Void> ready = !keys.isEmpty() && shouldTranslate(user)
            ? loadStateTracker.loadedFuture()
            : CompletableFuture.completedFuture(null);
        ready.whenCompleteAsync((ignored, loadError) -> {
            if (user.getChannel() == null || !user.getChannel().isActive() || user.get(ResourcePackLoadStateTracker.class) != loadStateTracker) {
                return;
            }
            if (loadError != null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Proceeding after incomplete resource pack downloads", loadError);
            }
            final CompletableFuture<ResourcePackStorage> storageFuture = ViaBedrock.getResourcePackServer() != null
                ? ViaBedrock.getResourcePackServer().prepareTask(() -> buildResourcePackStorage(loadStateTracker, keys, subpacks))
                : CompletableFuture.supplyAsync(() -> buildResourcePackStorage(loadStateTracker, keys, subpacks));
            storageFuture.whenCompleteAsync((storage, error) -> {
                if (user.getChannel() == null || !user.getChannel().isActive() || user.get(ResourcePackLoadStateTracker.class) != loadStateTracker) {
                    return;
                }
                user.remove(ResourcePackLoadStateTracker.class);
                if (error != null) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to prepare server resource packs", error);
                    user.put(new ResourcePackStorage(Collections.emptyList()));
                    sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
                    return;
                }
                user.put(storage);
                if (!keys.isEmpty() && shouldTranslate(user)) {
                    prepareJavaPack(user, storage);
                } else {
                    sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
                }
            }, user.getChannel().eventLoop());
        }, user.getChannel().eventLoop());
    }

    private static void handlePackDataInfo(final PacketWrapper wrapper) {
        wrapper.cancel();
        final String key = wrapper.read(BedrockTypes.STRING); // resource name
        long chunkSize = wrapper.read(BedrockTypes.UNSIGNED_INT_LE); // chunk size
        final long chunkCount = wrapper.read(BedrockTypes.UNSIGNED_INT_LE); // number of chunks
        final long size = wrapper.read(BedrockTypes.UNSIGNED_LONG_LE); // file size
        final byte[] hash = wrapper.read(BedrockTypes.BYTE_ARRAY); // file hash
        wrapper.read(Types.BOOLEAN); // is premium pack
        wrapper.read(Types.UNSIGNED_BYTE); // pack type

        final ResourcePackLoadStateTracker tracker = wrapper.user().get(ResourcePackLoadStateTracker.class);
        final ResourcePackDownloadTracker downloadTracker = wrapper.user().get(ResourcePackDownloadTracker.class);
        if (tracker == null || downloadTracker == null) {
            return;
        }
        if (chunkSize <= 0L && chunkCount > 0L && size > 0L) {
            chunkSize = (size + chunkCount - 1L) / chunkCount;
        }
        try {
            final ResourcePackDownloadTracker.Download download = downloadTracker.add(key, size, chunkSize, hash);
            requestNextChunk(wrapper.user(), download);
        } catch (final RuntimeException e) {
            tracker.markPackFailed(key, e);
        }
    }

    private static void handlePackChunkData(final PacketWrapper wrapper) {
        wrapper.cancel();
        final String key = wrapper.read(BedrockTypes.STRING); // resource name
        final long chunk = wrapper.read(BedrockTypes.UNSIGNED_INT_LE); // chunk id
        wrapper.read(BedrockTypes.UNSIGNED_LONG_LE); // byte offset
        final byte[] data = wrapper.read(BedrockTypes.BYTE_ARRAY); // chunk data

        final ResourcePackDownloadTracker downloadTracker = wrapper.user().get(ResourcePackDownloadTracker.class);
        final ResourcePackLoadStateTracker tracker = wrapper.user().get(ResourcePackLoadStateTracker.class);
        if (downloadTracker == null || tracker == null) {
            return;
        }
        final ResourcePackDownloadTracker.Download download = downloadTracker.get(key);
        if (download == null) {
            return;
        }
        try {
            final ResourcePack resourcePack = download.processDataChunk(chunk, data);
            if (resourcePack != null) {
                downloadTracker.remove(key);
                if (!keyMatchesPack(key, resourcePack)) {
                    throw new IllegalStateException("Downloaded pack UUID " + resourcePack.id() + " does not match " + key);
                }
                final ResourcePack.Key requestKey = tracker.findRequestKey(key, resourcePack.key());
                if (requestKey != null && !requestKey.equals(resourcePack.key())) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Downloaded resource pack version mismatch for " + requestKey + " (manifest has " + resourcePack.key() + "), continuing");
                }
                tracker.addRemoteResourcePack(requestKey, resourcePack);
            } else {
                requestNextChunk(wrapper.user(), download);
            }
        } catch (final RuntimeException e) {
            downloadTracker.remove(key);
            tracker.markPackFailed(key, e);
        }
    }

    private static void registerJavaResponse(final BedrockProtocol protocol) {
        final PacketHandler response = wrapper -> {
            wrapper.cancel();
            final UUID id = wrapper.read(Types.UUID); // id
            final int actionOrdinal = wrapper.read(Types.VAR_INT); // action
            final ResourcePackAction[] actions = ResourcePackAction.values();
            if (actionOrdinal < 0 || actionOrdinal >= actions.length) {
                return;
            }
            final ResourcePackAction action = actions[actionOrdinal];
            final UserConnection user = wrapper.user();
            final JavaPackSession session = user.get(JavaPackSession.class);
            if (session == null || !id.equals(session.packId)) {
                return;
            }
            if (action == ResourcePackAction.ACCEPTED || action == ResourcePackAction.DOWNLOADED) {
                return;
            }
            if (action != ResourcePackAction.SUCCESSFULLY_LOADED && action != ResourcePackAction.DECLINED && action != ResourcePackAction.DISCARDED) {
                ViaBedrock.getPlatform().getLogger().warning("Java resource pack failed to load: " + action);
            }
            finishJavaPack(user, session, action == ResourcePackAction.SUCCESSFULLY_LOADED);
        };
        protocol.registerServerboundTransition(ServerboundConfigurationPackets1_21_9.RESOURCE_PACK, null, response);
        protocol.registerServerbound(ServerboundPackets26_3.RESOURCE_PACK, null, response);
    }

    private static void requestNextChunk(final UserConnection user, final ResourcePackDownloadTracker.Download download) {
        final long nextChunk = download.nextPendingChunk();
        if (nextChunk < 0L) {
            download.cancelRetryTask();
            return;
        }
        sendChunkRequest(user, download.wireKey(), nextChunk);
        if (user.getChannel() != null && user.getChannel().eventLoop() != null) {
            download.setRetryTask(user.getChannel().eventLoop().schedule(() -> {
                if (user.getChannel() == null || !user.getChannel().isActive()) {
                    download.cancelRetryTask();
                    return;
                }
                final ResourcePackDownloadTracker downloadTracker = user.get(ResourcePackDownloadTracker.class);
                final ResourcePackLoadStateTracker loadTracker = user.get(ResourcePackLoadStateTracker.class);
                if (downloadTracker == null || loadTracker == null || downloadTracker.get(download.wireKey()) != download) {
                    download.cancelRetryTask();
                    return;
                }
                final long pendingChunk = download.nextPendingChunk();
                if (pendingChunk < 0L) {
                    download.cancelRetryTask();
                    return;
                }
                final int attempt = download.incrementRetryCount();
                if (attempt > MAX_CHUNK_RETRIES) {
                    downloadTracker.remove(download.wireKey());
                    loadTracker.markPackFailed(download.wireKey(), new IllegalStateException("Timed out waiting for resource pack chunk " + pendingChunk));
                    return;
                }
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Retrying resource pack chunk " + pendingChunk + " for " + download.wireKey() + " (attempt " + attempt + "/" + MAX_CHUNK_RETRIES + ")");
                requestNextChunk(user, download);
            }, CHUNK_RETRY_DELAY_MS, TimeUnit.MILLISECONDS));
        }
    }

    private static void sendChunkRequest(final UserConnection user, final String key, final long chunk) {
        final PacketWrapper resourcePackChunkRequest = PacketWrapper.create(ServerboundBedrockPackets.RESOURCE_PACK_CHUNK_REQUEST, user);
        resourcePackChunkRequest.write(BedrockTypes.STRING, key); // resource name
        resourcePackChunkRequest.write(BedrockTypes.UNSIGNED_INT_LE, chunk); // chunk
        resourcePackChunkRequest.sendToServer(BedrockProtocol.class);
    }

    private static boolean keyMatchesPack(final String wireKey, final ResourcePack resourcePack) {
        final String trimmed = wireKey.trim();
        if (trimmed.equalsIgnoreCase(resourcePack.key().toString()) || trimmed.equalsIgnoreCase(resourcePack.id().toString())) {
            return true;
        }
        final UUID wireUuid = parseUuid(trimmed);
        return wireUuid != null && wireUuid.equals(resourcePack.id());
    }

    private static UUID parseUuid(final String raw) {
        if (raw == null) {
            return null;
        }
        final String trimmed = raw.trim();
        final int underscore = trimmed.indexOf('_');
        final String uuidPart = underscore >= 0 ? trimmed.substring(0, underscore) : trimmed;
        try {
            return UUID.fromString(uuidPart);
        } catch (final IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean shouldTranslate(final UserConnection user) {
        return ViaBedrock.getConfig().shouldTranslateResourcePacks()
            && ViaBedrock.getResourcePackServer() != null
            && user.getProtocolInfo().protocolVersion().newerThanOrEqualTo(ProtocolConstants.JAVA_VERSION);
    }

    private static ResourcePackStorage buildResourcePackStorage(final ResourcePackLoadStateTracker loadStateTracker, final List<ResourcePack.Key> keys, final List<String> subpacks) {
        loadStateTracker.loadUnrequestedResourcePacks(keys.toArray(ResourcePack.Key[]::new));
        final List<ResourcePack> resourcePacks = new ArrayList<>();
        final Set<ResourcePack.Key> seen = new HashSet<>();
        for (int i = 0; i < keys.size(); i++) {
            final ResourcePack.Key key = keys.get(i);
            if (!seen.add(key)) {
                continue;
            }
            final ResourcePack resourcePack = loadStateTracker.getResourcePack(key);
            if (resourcePack != null) {
                final ResourcePackLoadStateTracker.Info info = loadStateTracker.getRequest(key);
                if (resourcePack.isContentEncrypted()) {
                    if (info == null || info.contentKey().length == 0) {
                        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Skipping encrypted resource pack with missing content key: " + key);
                        continue;
                    }
                    try {
                        resourcePack.decryptContent(info.contentKey(), info.contentId());
                        try {
                            Via.getManager().getProviders().get(ResourcePackProvider.class).save(resourcePack);
                        } catch (final Throwable e) {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to save resource pack: " + resourcePack.key(), e);
                        }
                    } catch (final Throwable e) {
                        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Skipping encrypted resource pack that failed to decrypt: " + key, e);
                        continue;
                    }
                }
                final String subpack = subpacks.get(i).isEmpty() && info != null ? info.subpack() : subpacks.get(i);
                if (resourcePack.hasSubpacks() && !resourcePack.hasSubpack(subpack)) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown resource pack subpack " + subpack + " for " + key);
                }
                resourcePacks.add(resourcePack.selectSubpack(subpack));
            } else {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing resource pack: " + key);
            }
        }
        for (int i = 0; i < resourcePacks.size(); i++) {
            for (ResourcePack.Key dependency : resourcePacks.get(i).dependencies()) {
                if (seen.add(dependency)) {
                    loadStateTracker.loadUnrequestedResourcePacks(new ResourcePack.Key[] {dependency});
                    final ResourcePack pack = loadStateTracker.getResourcePack(dependency);
                    if (pack != null && !pack.isContentEncrypted()) {
                        resourcePacks.add(pack);
                    } else {
                        ViaBedrock.getPlatform().getLogger().warning("Missing resource pack dependency: " + dependency);
                    }
                }
            }
        }
        return new ResourcePackStorage(resourcePacks);
    }

    private static void prepareJavaPack(final UserConnection user, final ResourcePackStorage storage) {
        if (ViaBedrock.getResourcePackServer() == null) {
            sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
            return;
        }
        ViaBedrock.getResourcePackServer().prepare(storage).whenCompleteAsync((pack, error) -> {
            if (user.getChannel() == null || !user.getChannel().isActive() || user.get(ResourcePackStorage.class) != storage) {
                return;
            }
            if (error != null || ViaBedrock.getResourcePackServer() == null) {
                if (error != null) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to convert server resource packs", error);
                }
                user.remove(JavaPackSession.class);
                sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
                return;
            }
            final UUID packToken = ViaBedrock.getResourcePackServer().addPack(user, pack);
            user.put(new JavaPackSession(pack.id(), packToken, loaded -> {
                if (loaded) {
                    storage.setLoadedOnJavaClient();
                }
                sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
            }));
            final PacketWrapper pop = PacketWrapper.create(ClientboundConfigurationPackets26_3.RESOURCE_PACK_POP, user);
            pop.write(Types.OPTIONAL_UUID, null);
            pop.send(BedrockProtocol.class);

            final PacketWrapper push = PacketWrapper.create(ClientboundConfigurationPackets26_3.RESOURCE_PACK_PUSH, user);
            push.write(Types.UUID, pack.id()); // id
            push.write(Types.STRING, packUrl(packToken)); // url
            push.write(Types.STRING, pack.sha1()); // hash
            push.write(Types.BOOLEAN, false); // required
            push.write(Types.OPTIONAL_TAG, TextUtil.stringToNbt(
                "\n§aThis server uses Bedrock resource packs. Apply their Java Edition conversion? "
                    + "If you decline, some textures and models may be missing.")
            ); // prompt
            push.send(BedrockProtocol.class);
        }, user.getChannel().eventLoop());
    }

    static void prepareServerBlockPack(final UserConnection user, final ResourcePackStorage storage,
                                       final BlockProperties[] definitions, final BlockStateRewriter blocks) {
        if (ViaBedrock.getResourcePackServer() != null && storage.isLoadedOnJavaClient() && !blocks.unmappedServerStates().isEmpty()
            && user.getProtocolInfo().protocolVersion().newerThanOrEqualTo(ProtocolVersion.v1_20_3)) {
            user.put(new PendingBlockPack(storage, definitions, blocks));
        }
    }

    static void sendPendingServerBlockPack(final UserConnection user) {
        final PendingBlockPack pending = user.remove(PendingBlockPack.class);
        final var server = ViaBedrock.getResourcePackServer();
        if (pending == null || server == null) {
            return;
        }
        final ResourcePackStorage storage = pending.storage();
        final BlockStateRewriter blocks = pending.blocks();
        server.prepareTask(() -> ServerBlockResourceRewriter.compile(storage, pending.definitions(), blocks.unmappedServerStates())).whenCompleteAsync((result, error) -> {
            if (!user.getChannel().isActive() || user.get(ResourcePackStorage.class) != storage || user.get(BlockStateRewriter.class) != blocks) {
                return;
            }
            if (error != null || result == null) {
                if (error != null) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Could not convert server block textures", error);
                }
                return;
            }
            final var pack = ConvertedResourcePackCache.describe(result.archive(), Map.of(), Map.of());
            final UUID token = server.addPack(user, pack);
            final JavaPackSession session = new JavaPackSession(pack.id(), token, loaded -> {
                if (loaded && user.get(BlockStateRewriter.class) == blocks) {
                    blocks.applyServerBlockVisuals(result.mappings());
                    user.get(ChunkTracker.class).refreshBlockVisuals(result.mappings().keySet());
                }
            });
            user.put(session);
            final PacketWrapper push = PacketWrapper.create(ClientboundPackets26_3.RESOURCE_PACK_PUSH, user);
            push.write(Types.UUID, pack.id());
            push.write(Types.STRING, packUrl(token));
            push.write(Types.STRING, pack.sha1());
            push.write(Types.BOOLEAN, false);
            push.write(Types.OPTIONAL_TAG, null);
            push.send(BedrockProtocol.class);
            user.getChannel().eventLoop().schedule(() -> {
                if (user.getChannel().isActive() && user.get(JavaPackSession.class) == session) {
                    finishJavaPack(user, session, false);
                }
            }, 30L, TimeUnit.SECONDS);
        }, user.getChannel().eventLoop());
    }

    private static void finishJavaPack(final UserConnection user, final JavaPackSession session, final boolean loaded) {
        user.remove(JavaPackSession.class);
        if (ViaBedrock.getResourcePackServer() != null) {
            ViaBedrock.getResourcePackServer().removePack(session.packToken);
        }
        session.onComplete.accept(loaded);
    }

    private static void sendBedrockResponse(final UserConnection user, final ResourcePackResponse status, final String name) {
        final PacketWrapper response = PacketWrapper.create(ServerboundBedrockPackets.RESOURCE_PACK_CLIENT_RESPONSE, user);
        response.write(BedrockTypes.UNSIGNED_VAR_INT, status.getValue()); // status
        response.write(BedrockTypes.STRING, name); // status name
        response.sendToServer(BedrockProtocol.class);
    }

    private static String packUrl(final UUID token) {
        final String base = ViaBedrock.getResourcePackServer().getUrl();
        return base + (base.contains("?") ? "&" : "?") + "token=" + token;
    }

    private ResourcePackPackets() {
    }

    private record PendingBlockPack(ResourcePackStorage storage, BlockProperties[] definitions, BlockStateRewriter blocks) implements StorableObject {
    }

    private static final class JavaPackSession implements StorableObject {
        private final UUID packId;
        private final UUID packToken;
        private final Consumer<Boolean> onComplete;

        private JavaPackSession(final UUID packId, final UUID packToken, final Consumer<Boolean> onComplete) {
            this.packId = packId;
            this.packToken = packToken;
            this.onComplete = onComplete;
        }
    }

}
