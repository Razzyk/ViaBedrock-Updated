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
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;
import net.raphimc.viabedrock.api.resourcepack.http.BedrockPackDownloader;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ResourcePackResponse;
import net.raphimc.viabedrock.protocol.provider.ResourcePackProvider;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.net.URL;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

public class ResourcePackLoadStateTracker extends StoredObject {

    private final Map<ResourcePack.Key, Info> requests = new LinkedHashMap<>();
    private final Map<ResourcePack.Key, ResourcePack> resourcePacks = new ConcurrentHashMap<>();
    private final Set<ResourcePack.Key> completedRequests = ConcurrentHashMap.newKeySet();
    private final AtomicInteger remainingResourcePackCount = new AtomicInteger();
    private final ExecutorService executor = new ForkJoinPool(Runtime.getRuntime().availableProcessors(), pool -> {
        final ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
        thread.setName("ViaBedrock ResourcePack Executor");
        return thread;
    }, null, true);
    private final CompletableFuture<Void> loadFuture = new CompletableFuture<>();
    private boolean javaClientAccepted;
    private boolean stackReceived;

    public ResourcePackLoadStateTracker(final UserConnection user, final ResourcePackLoadStateTracker.Info[] infos) {
        super(user);
        for (Info info : infos) {
            this.requests.put(info.key(), info);
        }
        this.remainingResourcePackCount.set(this.requests.size());
        if (this.requests.isEmpty()) {
            this.loadFuture.complete(null);
        }
    }

    public Info getRequest(final ResourcePack.Key key) {
        final Info exact = this.requests.get(key);
        if (exact != null || key == null) {
            return exact;
        }
        for (Info info : this.requests.values()) {
            if (info.key().id().equals(key.id())) {
                return info;
            }
        }
        return null;
    }

    public ResourcePack.Key findRequestKey(final String wireKey, final ResourcePack.Key parsedKey) {
        if (parsedKey != null && this.requests.containsKey(parsedKey)) {
            return parsedKey;
        }
        if (wireKey != null) {
            final String trimmed = wireKey.trim();
            for (ResourcePack.Key candidate : this.requests.keySet()) {
                if (candidate.toString().equalsIgnoreCase(trimmed) || candidate.id().toString().equalsIgnoreCase(trimmed)) {
                    return candidate;
                }
            }
        }
        UUID id = parsedKey != null ? parsedKey.id() : null;
        if (id == null && wireKey != null) {
            final String trimmed = wireKey.trim();
            final int underscore = trimmed.indexOf('_');
            final String uuidPart = underscore >= 0 ? trimmed.substring(0, underscore) : trimmed;
            try {
                id = UUID.fromString(uuidPart);
            } catch (final IllegalArgumentException ignored) {
            }
        }
        if (id != null) {
            for (ResourcePack.Key candidate : this.requests.keySet()) {
                if (candidate.id().equals(id)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    public void addRemoteResourcePack(final ResourcePack resourcePack) {
        this.addRemoteResourcePack(this.findRequestKey(null, resourcePack.key()), resourcePack);
    }

    public void addRemoteResourcePack(final ResourcePack.Key requestKey, final ResourcePack resourcePack) {
        try {
            Via.getManager().getProviders().get(ResourcePackProvider.class).save(resourcePack);
        } catch (final Throwable e) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to save resource pack: " + resourcePack.key(), e);
        }
        this.addLocalResourcePack(requestKey, resourcePack);
    }

    public void addLocalResourcePack(final ResourcePack resourcePack) {
        this.addLocalResourcePack(this.findRequestKey(null, resourcePack.key()), resourcePack);
    }

    public void addLocalResourcePack(final ResourcePack.Key requestKey, final ResourcePack resourcePack) {
        final ResourcePack.Key targetKey = requestKey != null && this.requests.containsKey(requestKey) ? requestKey : resourcePack.key();
        if (!this.requests.containsKey(targetKey) || !this.completedRequests.add(targetKey)) {
            return;
        }
        this.resourcePacks.put(targetKey, resourcePack);
        if (!targetKey.equals(resourcePack.key())) {
            this.resourcePacks.putIfAbsent(resourcePack.key(), resourcePack);
        }
        if (this.remainingResourcePackCount.decrementAndGet() == 0) {
            ViaBedrock.getPlatform().getLogger().log(Level.INFO, "All resource packs have been loaded");
            this.loadFuture.complete(null);
        }
    }

    public void markPackFailed(final String wireKey, final Throwable error) {
        final ResourcePack.Key requestKey = this.findRequestKey(wireKey, null);
        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to download resource pack " + (requestKey != null ? requestKey : wireKey), error);
        if (requestKey != null && this.completedRequests.add(requestKey)) {
            if (this.remainingResourcePackCount.decrementAndGet() == 0) {
                this.loadFuture.complete(null);
            }
        }
    }

    public ResourcePack getResourcePack(final ResourcePack.Key key) {
        final ResourcePack exact = this.resourcePacks.get(key);
        if (exact != null || key == null) {
            return exact;
        }
        for (Map.Entry<ResourcePack.Key, ResourcePack> entry : this.resourcePacks.entrySet()) {
            if (entry.getKey().id().equals(key.id())) {
                return entry.getValue();
            }
        }
        return null;
    }

    public void fail(final Throwable error) {
        this.loadFuture.completeExceptionally(error);
    }

    public CompletableFuture<Void> loadRequestedResourcePacks() {
        if (this.requests.isEmpty()) {
            this.loadFuture.complete(null);
            return this.loadFuture;
        }
        final List<Callable<Void>> asyncTasks = new ArrayList<>();
        final List<ResourcePack.Key> downloadList = Collections.synchronizedList(new ArrayList<>());
        for (Info info : this.requests.values()) {
            if (BedrockProtocol.MAPPINGS.getBedrockResourcePacks().containsKey(info.key())) {
                this.addLocalResourcePack(info.key(), BedrockProtocol.MAPPINGS.getBedrockResourcePacks().get(info.key()));
            } else if (Via.getManager().getProviders().get(ResourcePackProvider.class).has(info.key())) {
                asyncTasks.add(() -> {
                    try {
                        this.addLocalResourcePack(info.key(), Via.getManager().getProviders().get(ResourcePackProvider.class).load(info.key()));
                    } catch (final Throwable e) {
                        if (!(e instanceof InterruptedException) && !(e.getCause() instanceof InterruptedException)) {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to load cached resource pack: " + info.key(), e);
                            downloadList.add(info.key());
                        }
                    }
                    return null;
                });
            } else if (info.httpUrl() != null) {
                asyncTasks.add(() -> {
                    try {
                        final BedrockPackDownloader downloader = new BedrockPackDownloader(info.httpUrl());
                        final byte[] data = downloader.download();
                        final ResourcePackDownloadTracker downloads = this.user().get(ResourcePackDownloadTracker.class);
                        if (downloads != null) {
                            downloads.reserve(data.length);
                        }
                        final ResourcePack resourcePack;
                        try {
                            resourcePack = new ResourcePack(new ZipContent(data));
                        } catch (final Throwable e) {
                            if (downloads != null) {
                                downloads.release(data.length);
                            }
                            throw e;
                        }
                        if (!resourcePack.id().equals(info.key().id())) {
                            if (downloads != null) {
                                downloads.release(data.length);
                            }
                            throw new IllegalStateException("Downloaded pack UUID " + resourcePack.id() + " does not match expected " + info.key().id());
                        }
                        if (!resourcePack.key().equals(info.key())) {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "CDN resource pack version mismatch for " + info.key() + " (manifest has " + resourcePack.key() + "), continuing");
                        }
                        this.addRemoteResourcePack(info.key(), resourcePack);
                    } catch (final Throwable e) {
                        if (!(e instanceof InterruptedException) && !(e.getCause() instanceof InterruptedException)) {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to download CDN resource pack " + info.key() + ", falling back to game protocol", e);
                            downloadList.add(info.key());
                        }
                    }
                    return null;
                });
            } else {
                downloadList.add(info.key());
            }
        }
        CompletableFuture.runAsync(() -> {
            if (asyncTasks.isEmpty()) {
                return;
            }
            try {
                for (Future<Void> future : this.executor.invokeAll(asyncTasks, 2, TimeUnit.MINUTES)) {
                    try {
                        future.get();
                    } catch (final CancellationException ignored) {
                    }
                }
            } catch (final InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } catch (final ExecutionException e) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Error while loading local/CDN resource packs", e);
            }
        }, this.executor).thenRun(() -> {
            for (ResourcePack.Key key : this.requests.keySet()) {
                if (!this.completedRequests.contains(key) && !downloadList.contains(key)) {
                    downloadList.add(key);
                }
            }
            if (!downloadList.isEmpty()) {
                ViaBedrock.getPlatform().getLogger().log(Level.INFO, "Downloading " + downloadList.size() + " resource packs over the game protocol");
                final PacketWrapper resourcePackClientResponse = PacketWrapper.create(ServerboundBedrockPackets.RESOURCE_PACK_CLIENT_RESPONSE, this.user());
                resourcePackClientResponse.write(BedrockTypes.UNSIGNED_VAR_INT, ResourcePackResponse.Downloading.getValue()); // status
                resourcePackClientResponse.write(BedrockTypes.STRING, "downloading"); // #blameMojang
                resourcePackClientResponse.write(BedrockTypes.STRING_ARRAY, downloadList.stream().map(ResourcePack.Key::toString).toArray(String[]::new)); // downloading packs
                resourcePackClientResponse.scheduleSendToServer(BedrockProtocol.class);
            } else {
                this.loadFuture.complete(null);
            }
        }).exceptionally(e -> {
            this.loadFuture.completeExceptionally(e);
            return null;
        });
        return this.loadFuture.orTimeout(5, TimeUnit.MINUTES);
    }

    public void loadUnrequestedResourcePacks(final ResourcePack.Key[] keys) {
        for (ResourcePack.Key key : keys) {
            if (this.resourcePacks.containsKey(key)) {
                continue;
            }
            if (BedrockProtocol.MAPPINGS.getBedrockResourcePacks().containsKey(key)) {
                this.resourcePacks.put(key, BedrockProtocol.MAPPINGS.getBedrockResourcePacks().get(key));
            } else if (Via.getManager().getProviders().get(ResourcePackProvider.class).has(key)) {
                try {
                    this.resourcePacks.put(key, Via.getManager().getProviders().get(ResourcePackProvider.class).load(key));
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to load resource pack: " + key, e);
                }
            }
        }
    }

    @Override
    public void onRemove() {
        this.executor.shutdownNow();
    }

    public boolean hasJavaClientAccepted() {
        return this.javaClientAccepted;
    }

    public void setJavaClientAccepted() {
        this.javaClientAccepted = true;
    }

    public boolean hasReceivedStack() {
        return this.stackReceived;
    }

    public CompletableFuture<Void> loadedFuture() {
        return this.loadFuture;
    }

    public boolean markStackReceived() {
        if (this.stackReceived) {
            return false;
        }
        this.stackReceived = true;
        return true;
    }

    public record Info(ResourcePack.Key key, byte[] contentKey, String contentId, URL httpUrl, String subpack) {
    }

}
