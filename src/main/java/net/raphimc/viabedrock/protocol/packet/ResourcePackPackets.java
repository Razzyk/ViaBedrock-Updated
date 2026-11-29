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
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_21_7to1_21_9.packet.ServerboundConfigurationPackets1_21_9;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundConfigurationPackets26_3;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.util.TextUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ResourcePackResponse;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ResourcePackAction;
import net.raphimc.viabedrock.protocol.model.Experiment;
import net.raphimc.viabedrock.protocol.provider.ResourcePackProvider;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackDownloadTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackLoadStateTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.logging.Level;

public final class ResourcePackPackets {

    private static final UUID CONSENT_ID = UUID.nameUUIDFromBytes("viabedrock:pack_consent".getBytes(StandardCharsets.UTF_8));

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientboundTransition(ClientboundBedrockPackets.RESOURCE_PACKS_INFO,
            ClientboundConfigurationPackets26_3.RESOURCE_PACK_PUSH, (PacketHandler) wrapper -> {
                if (wrapper.user().has(ResourcePackLoadStateTracker.class) || wrapper.user().has(ResourcePackStorage.class)) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Received RESOURCE_PACKS_INFO after resource pack negotiation was already started/finished");
                    wrapper.cancel();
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
                    try {
                        final String cdnUrlString = wrapper.read(BedrockTypes.STRING); // cdn url
                        if (!cdnUrlString.isEmpty()) {
                            cdnUrl = new URL(cdnUrlString);
                        }
                    } catch (final MalformedURLException ignored) {
                    }
                    infos[i] = new ResourcePackLoadStateTracker.Info(new ResourcePack.Key(id, version), contentKey, contentId, cdnUrl, subpack);
                }
                wrapper.user().put(new ResourcePackLoadStateTracker(wrapper.user(), infos));

                if (ViaBedrock.getConfig().shouldTranslateResourcePacks() && wrapper.user().getProtocolInfo().protocolVersion().newerThanOrEqualTo(ProtocolConstants.JAVA_VERSION)) {
                    final byte[] consentPack = ResourcePackRewriter.consentPack();
                    final UUID httpToken = ViaBedrock.getResourcePackServer().addPack(wrapper.user(), consentPack);
                    wrapper.user().put(new JavaPackSession(httpToken));
                    wrapper.write(Types.UUID, CONSENT_ID); // id
                    wrapper.write(Types.STRING, packUrl(httpToken)); // url
                    wrapper.write(Types.STRING, sha1(consentPack)); // hash
                    wrapper.write(Types.BOOLEAN, false); // required
                    wrapper.write(Types.OPTIONAL_TAG, TextUtil.stringToNbt(
                        "\n§aIf you press 'Yes', the resource packs will be downloaded and converted to the Java Edition format. "
                            + "This may take a while, depending on your internet connection and the size of the packs. "
                            + "If you press 'No', you can join without loading the resource packs but you will have a worse gameplay experience.")
                    ); // prompt
                } else {
                    wrapper.cancel();
                    sendBedrockResponse(wrapper.user(), ResourcePackResponse.DownloadingFinished, "downloadingfinished");
                }
            }, State.PLAY, (PacketHandler) PacketWrapper::cancel // Bedrock client ignores resource packs after the initial info packet
        );
        protocol.registerClientbound(ClientboundBedrockPackets.RESOURCE_PACK_STACK, null, wrapper -> {
            wrapper.cancel();
            final ResourcePackLoadStateTracker loadStateTracker = wrapper.user().remove(ResourcePackLoadStateTracker.class);
            if (loadStateTracker != null) {
                wrapper.read(Types.BOOLEAN); // resource pack required
                final ResourcePack.Key[] keys = new ResourcePack.Key[wrapper.read(BedrockTypes.UNSIGNED_VAR_INT)]; // resource packs size
                final String[] subpacks = new String[keys.length];
                for (int i = 0; i < keys.length; i++) {
                    final UUID id = UUID.fromString(wrapper.read(BedrockTypes.STRING)); // id
                    final String version = wrapper.read(BedrockTypes.STRING); // version
                    subpacks[i] = wrapper.read(BedrockTypes.STRING); // subpack name
                    keys[i] = new ResourcePack.Key(id, version);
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

                loadStateTracker.loadUnrequestedResourcePacks(keys);
                final List<ResourcePack> resourcePacks = new ArrayList<>();
                final Set<ResourcePack.Key> seen = new HashSet<>();
                for (int i = 0; i < keys.length; i++) {
                    final ResourcePack.Key key = keys[i];
                    if (!seen.add(key)) {
                        continue;
                    }
                    final ResourcePack resourcePack = loadStateTracker.getResourcePack(key);
                    if (resourcePack != null) {
                        final ResourcePackLoadStateTracker.Info info = loadStateTracker.getRequest(key);
                        if (info != null && info.contentKey().length > 0 && resourcePack.isContentEncrypted()) {
                            resourcePack.decryptContent(info.contentKey(), info.contentId());
                            try {
                                Via.getManager().getProviders().get(ResourcePackProvider.class).save(resourcePack);
                            } catch (final Throwable e) {
                                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to save resource pack: " + resourcePack.key(), e);
                            }
                        }
                        final String subpack = subpacks[i].isEmpty() && info != null ? info.subpack() : subpacks[i];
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
                            if (pack != null) {
                                resourcePacks.add(pack);
                            } else {
                                ViaBedrock.getPlatform().getLogger().warning("Missing resource pack dependency: " + dependency);
                            }
                        }
                    }
                }
                wrapper.user().put(new ResourcePackStorage(resourcePacks));
            }

            final UserConnection user = wrapper.user();
            final JavaPackSession javaSession = user.get(JavaPackSession.class);
            if (loadStateTracker == null || !loadStateTracker.hasJavaClientAccepted() || javaSession == null) {
                sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
            } else {
                prepareJavaPack(user, javaSession, user.get(ResourcePackStorage.class));
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.RESOURCE_PACK_DATA_INFO, null, wrapper -> {
            wrapper.cancel();
            final String key = wrapper.read(BedrockTypes.STRING); // resource name
            final long chunkSize = wrapper.read(BedrockTypes.UNSIGNED_INT_LE); // chunk size
            wrapper.read(BedrockTypes.UNSIGNED_INT_LE); // number of chunks (Ignored by the Bedrock client)
            final long size = wrapper.read(BedrockTypes.UNSIGNED_LONG_LE); // file size
            final byte[] hash = wrapper.read(BedrockTypes.BYTE_ARRAY); // file hash
            wrapper.read(Types.BOOLEAN); // is premium pack
            wrapper.read(Types.UNSIGNED_BYTE); // pack type

            final ResourcePackDownloadTracker.Download download = wrapper.user().get(ResourcePackDownloadTracker.class).add(key, size, chunkSize, hash);
            for (long chunk = 0; chunk < download.receivedChunks().length; chunk++) {
                final PacketWrapper resourcePackChunkRequest = wrapper.create(ServerboundBedrockPackets.RESOURCE_PACK_CHUNK_REQUEST);
                resourcePackChunkRequest.write(BedrockTypes.STRING, key); // resource name
                resourcePackChunkRequest.write(BedrockTypes.UNSIGNED_INT_LE, chunk); // chunk
                resourcePackChunkRequest.sendToServer(BedrockProtocol.class);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.RESOURCE_PACK_CHUNK_DATA, null, wrapper -> {
            wrapper.cancel();
            final String key = wrapper.read(BedrockTypes.STRING); // resource name
            final long chunk = wrapper.read(BedrockTypes.UNSIGNED_INT_LE); // chunk id
            wrapper.read(BedrockTypes.UNSIGNED_LONG_LE); // byte offset
            final byte[] data = wrapper.read(BedrockTypes.BYTE_ARRAY); // chunk data

            final ResourcePackDownloadTracker downloadTracker = wrapper.user().get(ResourcePackDownloadTracker.class);
            final ResourcePackDownloadTracker.Download download = downloadTracker.get(key);
            final ResourcePackLoadStateTracker tracker = wrapper.user().get(ResourcePackLoadStateTracker.class);
            if (download == null || tracker == null) {
                return;
            }
            try {
                final ResourcePack resourcePack = download.processDataChunk(chunk, data);
                if (resourcePack != null) {
                    downloadTracker.remove(key);
                    if (!key.equals(resourcePack.key().toString()) && !key.equalsIgnoreCase(resourcePack.id().toString())) {
                        throw new IllegalStateException("Downloaded pack key does not match " + key);
                    }
                    tracker.addRemoteResourcePack(resourcePack);
                }
            } catch (final RuntimeException e) {
                downloadTracker.remove(key);
                tracker.fail(e);
            }
        });

        protocol.registerServerboundTransition(ServerboundConfigurationPackets1_21_9.RESOURCE_PACK, ServerboundBedrockPackets.RESOURCE_PACK_CLIENT_RESPONSE, wrapper -> {
            wrapper.cancel();
            final UUID id = wrapper.read(Types.UUID); // id
            final ResourcePackAction action = ResourcePackAction.values()[wrapper.read(Types.VAR_INT)]; // action
            final UserConnection user = wrapper.user();
            final JavaPackSession session = user.get(JavaPackSession.class);
            if (session == null) {
                return;
            }
            if (id.equals(CONSENT_ID)) {
                handleConsent(user, session, action);
            } else if (id.equals(session.packId) && action != ResourcePackAction.ACCEPTED && action != ResourcePackAction.DOWNLOADED) {
                if (action == ResourcePackAction.SUCCESSFULLY_LOADED) {
                    user.get(ResourcePackStorage.class).setLoadedOnJavaClient();
                } else {
                    ViaBedrock.getPlatform().getLogger().warning("Java resource pack failed to load: " + action);
                }
                ViaBedrock.getResourcePackServer().removePack(session.packToken);
                user.remove(JavaPackSession.class);
                sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
            }
        });
    }

    private static void handleConsent(final UserConnection user, final JavaPackSession session, final ResourcePackAction action) {
        if (action != ResourcePackAction.ACCEPTED && action != ResourcePackAction.DOWNLOADED) {
            ViaBedrock.getResourcePackServer().removePack(session.consentToken);
        }
        if (session.consentAnswered || action == ResourcePackAction.DOWNLOADED) {
            return;
        }
        session.consentAnswered = true;
        final ResourcePackLoadStateTracker loadStateTracker = user.get(ResourcePackLoadStateTracker.class);
        if (action != ResourcePackAction.ACCEPTED || loadStateTracker == null) {
            user.remove(JavaPackSession.class);
            sendBedrockResponse(user, ResourcePackResponse.DownloadingFinished, "downloadingfinished");
            return;
        }
        loadStateTracker.setJavaClientAccepted();
        loadStateTracker.loadRequestedResourcePacks().whenCompleteAsync((result, error) -> {
            if (!user.getChannel().isActive()) {
                return;
            }
            if (error != null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to load server resource packs", error);
                user.remove(JavaPackSession.class);
            }
            sendBedrockResponse(user, ResourcePackResponse.DownloadingFinished, "downloadingfinished");
        }, user.getChannel().eventLoop());
    }

    private static void prepareJavaPack(final UserConnection user, final JavaPackSession session, final ResourcePackStorage storage) {
        CompletableFuture.supplyAsync(() -> {
            try {
                return ResourcePackRewriter.bedrockToJava(storage).toZip();
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CompletionException(e);
            } catch (final IOException e) {
                throw new CompletionException(e);
            }
        }).whenCompleteAsync((bytes, error) -> {
            if (!user.getChannel().isActive()) {
                return;
            }
            if (error != null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to convert server resource packs", error);
                user.remove(JavaPackSession.class);
                sendBedrockResponse(user, ResourcePackResponse.ResourcePackStackFinished, "resourcepackstackfinished");
                return;
            }
            final String hash = sha1(bytes);
            session.packId = UUID.nameUUIDFromBytes(hash.getBytes(StandardCharsets.UTF_8));
            session.packToken = ViaBedrock.getResourcePackServer().addPack(user, bytes);
            final PacketWrapper push = PacketWrapper.create(ClientboundConfigurationPackets26_3.RESOURCE_PACK_PUSH, user);
            push.write(Types.UUID, session.packId); // id
            push.write(Types.STRING, packUrl(session.packToken)); // url
            push.write(Types.STRING, hash); // hash
            push.write(Types.BOOLEAN, false); // required
            push.write(Types.OPTIONAL_TAG, null); // prompt
            push.send(BedrockProtocol.class);
        }, user.getChannel().eventLoop());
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

    private static String sha1(final byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private ResourcePackPackets() {
    }

    private static final class JavaPackSession implements StorableObject {
        private final UUID consentToken;
        private boolean consentAnswered;
        private UUID packId;
        private UUID packToken;

        private JavaPackSession(final UUID consentToken) {
            this.consentToken = consentToken;
        }
    }

}
