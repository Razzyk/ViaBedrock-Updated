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
package net.raphimc.viabedrock.api.resourcepack.http;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.ResourcePackExecutor;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.platform.ViaBedrockConfig;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.logging.Level;

public class ConvertedResourcePackCache {

    private static final int ZIP_FORMAT_VERSION = 2;
    private static final String CONVERSION_VERSION = "resolved-model-textures-and-appearance-7";
    private static final int RESOURCE_FORMAT_VERSION = 2;
    private static final int MAX_COMPLETED_PACKS = 4;
    private static final long MAX_COMPLETED_BYTES = 64L * 1024L * 1024L;
    private static final long MAX_DISK_BYTES = 1L << 30;
    private static final long RECENT_USE_MILLIS = TimeUnit.HOURS.toMillis(1);

    private final Path directory;
    private final ViaBedrockConfig.PackCacheMode mode;
    private final Function<ResourcePackStorage, Content> converter;
    private final ResourcePackExecutor executor = new ResourcePackExecutor(2, 64, "ViaBedrock Resource Pack Converter");
    private final Map<String, CompletableFuture<Pack>> pending = new HashMap<>();
    private final LinkedHashMap<String, Pack> completed = new LinkedHashMap<>(16, 0.75F, true);
    private final int maxCompletedPacks;
    private final long maxCompletedBytes;
    private final long maxDiskBytes;
    private long completedBytes;
    private boolean stopped;

    public ConvertedResourcePackCache(final Path directory, final ViaBedrockConfig.PackCacheMode mode) {
        this(directory, mode, storage -> {
            try {
                final long start = System.nanoTime();
                final Content content = ResourcePackRewriter.bedrockToJava(storage);
                ViaBedrock.getPlatform().getLogger().log(Level.INFO, "Converted resource packs in " + ((System.nanoTime() - start) / 1_000_000L) + "ms");
                return content;
            } catch (final Exception e) {
                throw new CompletionException("Failed to convert resource packs", e);
            }
        });
    }

    ConvertedResourcePackCache(final Path directory, final ViaBedrockConfig.PackCacheMode mode, final Function<ResourcePackStorage, Content> converter) {
        this(directory, mode, converter, MAX_COMPLETED_PACKS, MAX_COMPLETED_BYTES, MAX_DISK_BYTES);
    }

    ConvertedResourcePackCache(final Path directory, final ViaBedrockConfig.PackCacheMode mode, final Function<ResourcePackStorage, Content> converter,
                               final int maxCompletedPacks, final long maxCompletedBytes, final long maxDiskBytes) {
        this.directory = directory;
        this.mode = mode;
        this.converter = converter;
        this.maxCompletedPacks = maxCompletedPacks;
        this.maxCompletedBytes = maxCompletedBytes;
        this.maxDiskBytes = maxDiskBytes;
    }

    public CompletableFuture<Pack> prepare(final ResourcePackStorage storage) {
        if (this.mode == ViaBedrockConfig.PackCacheMode.DISABLED) {
            return this.executor.submit(() -> this.convert(storage));
        }
        return this.executor.submit(() -> fingerprint(storage.getPackStackTopToBottom())).thenCompose(key ->
            this.prepare(key, storage).thenApply(pack -> {
                storage.getConverterData().putAll(pack.converterData());
                storage.getConvertedSounds().putAll(pack.convertedSounds());
                return pack;
            }));
    }

    synchronized CompletableFuture<Pack> prepare(final String key, final ResourcePackStorage storage) {
        final Pack cached = this.completed.get(key);
        if (cached != null) {
            if (cached.path() != null) {
                touch(this.directory.resolve(key + ConverterDataManifest.SUFFIX));
                touch(cached.path());
            }
            return CompletableFuture.completedFuture(cached);
        }
        final CompletableFuture<Pack> existing = this.pending.get(key);
        if (existing != null) {
            return existing;
        }
        final CompletableFuture<Pack> future = new CompletableFuture<>();
        this.pending.put(key, future);
        this.executor.submit(() -> this.mode == ViaBedrockConfig.PackCacheMode.DISK ? this.loadOrConvert(key, storage) : this.convert(storage)).whenComplete((pack, error) -> {
            synchronized (this) {
                this.pending.remove(key, future);
                if (error == null && !this.stopped) {
                    this.retain(key, pack);
                }
            }
            if (error == null) {
                future.complete(pack);
            } else {
                future.completeExceptionally(error);
            }
        });
        return future;
    }

    public void stop() {
        synchronized (this) {
            this.stopped = true;
            this.completed.clear();
            this.completedBytes = 0L;
        }
        this.executor.stop();
    }

    private void retain(final String key, final Pack pack) {
        final long bytes = retainedBytes(pack);
        if (this.maxCompletedPacks <= 0 || bytes > this.maxCompletedBytes) {
            return;
        }
        this.completed.put(key, pack);
        this.completedBytes += bytes;
        final Iterator<Map.Entry<String, Pack>> entries = this.completed.entrySet().iterator();
        while (this.completed.size() > this.maxCompletedPacks || this.completedBytes > this.maxCompletedBytes) {
            this.completedBytes -= retainedBytes(entries.next().getValue());
            entries.remove();
        }
    }

    private static long retainedBytes(final Pack pack) {
        long bytes = 256L + (pack.bytes() == null ? 0L : pack.bytes().length);
        for (final Map.Entry<String, Object> entry : pack.converterData().entrySet()) {
            bytes += 128L + 2L * entry.getKey().length();
            if (entry.getValue() instanceof String text) {
                bytes += 2L * text.length();
            }
        }
        for (final Map.Entry<String, String> entry : pack.convertedSounds().entrySet()) {
            bytes += 64L + 2L * (entry.getKey().length() + entry.getValue().length());
        }
        return bytes;
    }

    private Pack loadOrConvert(final String key, final ResourcePackStorage storage) {
        try {
            Files.createDirectories(this.directory);
            final Path index = this.directory.resolve(key + ConverterDataManifest.SUFFIX);
            if (Files.isRegularFile(index)) {
                try {
                    final ConverterDataManifest.Index cached = ConverterDataManifest.decodeIndex(Files.readString(index));
                    final Path cachedPath = this.directory.resolve(cached.sha1() + ".zip");
                    if (Files.isRegularFile(cachedPath)) {
                        final Pack pack = describe(cachedPath, cached.converterData(), cached.convertedSounds());
                        if (pack.sha1().equals(cached.sha1())) {
                            touch(index);
                            touch(cachedPath);
                            return pack;
                        }
                    }
                } catch (final IOException | RuntimeException ignored) {
                    // Rebuild damaged ZIPs or incompatible cache indexes.
                }
            }

            final Content content = this.converter.apply(storage);
            final Map<String, Object> metadata = Map.copyOf(storage.getConverterData());
            final Map<String, String> sounds = Map.copyOf(storage.getConvertedSounds());
            final Path temporary = Files.createTempFile(this.directory, "conversion-", ".tmp");
            try {
                final MessageDigest digest = digest("SHA-1");
                try (OutputStream out = new BufferedOutputStream(new DigestOutputStream(Files.newOutputStream(temporary), digest), 64 * 1024)) {
                    content.writeZip(out);
                }
                final String sha1 = HexFormat.of().formatHex(digest.digest());
                final UUID id = UUID.nameUUIDFromBytes(("ViaBedrock:" + sha1).getBytes(StandardCharsets.UTF_8));
                final long size = Files.size(temporary);
                final Path path = this.directory.resolve(sha1 + ".zip");
                final byte[] entry = ConverterDataManifest.encodeIndex(sha1, metadata, sounds);
                moveAtomically(temporary, path);
                writeAtomically(index, entry);
                this.evictDiskEntries(path);
                return new Pack(path, null, size, sha1, id, metadata, sounds);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (final Exception e) {
            throw new CompletionException("Failed to prepare converted resource pack", e);
        }
    }

    private void evictDiskEntries(final Path written) {
        final Set<Path> retained = new HashSet<>();
        retained.add(written);
        synchronized (this) {
            for (final Pack pack : this.completed.values()) {
                if (pack.path() != null) {
                    retained.add(pack.path());
                }
            }
        }
        try (var paths = Files.list(this.directory)) {
            final List<Path> candidates = paths.filter(path -> {
                final String name = path.getFileName().toString();
                return name.endsWith(".zip") || name.endsWith(ConverterDataManifest.SUFFIX);
            }).toList();
            evictLeastRecentlyUsed(candidates, this.maxDiskBytes, retained, System.currentTimeMillis() - RECENT_USE_MILLIS);
        } catch (final IOException | RuntimeException ignored) {
        }
    }

    private Pack convert(final ResourcePackStorage storage) {
        try {
            final Content content = this.converter.apply(storage);
            return describe(content.toZip(), storage.getConverterData(), storage.getConvertedSounds());
        } catch (final Exception e) {
            throw new CompletionException("Failed to convert resource packs", e);
        }
    }

    static Pack describe(final Path path, final Map<String, Object> converterData, final Map<String, String> convertedSounds) throws IOException {
        final MessageDigest digest = digest("SHA-1");
        try (var input = Files.newInputStream(path)) {
            final byte[] buffer = new byte[64 * 1024];
            int length;
            while ((length = input.read(buffer)) != -1) {
                digest.update(buffer, 0, length);
            }
        }
        final String sha1 = HexFormat.of().formatHex(digest.digest());
        final UUID id = UUID.nameUUIDFromBytes(("ViaBedrock:" + sha1).getBytes(StandardCharsets.UTF_8));
        return new Pack(path, null, Files.size(path), sha1, id, converterData, convertedSounds);
    }

    public static Pack describe(final byte[] bytes, final Map<String, Object> converterData, final Map<String, String> convertedSounds) {
        final String sha1 = HexFormat.of().formatHex(digest("SHA-1").digest(bytes));
        final UUID id = UUID.nameUUIDFromBytes(("ViaBedrock:" + sha1).getBytes(StandardCharsets.UTF_8));
        return new Pack(null, bytes, bytes.length, sha1, id, converterData, convertedSounds);
    }

    static String fingerprint(final Collection<ResourcePack> packs) {
        final MessageDigest digest = digest("SHA-256");
        try (DataOutputStream output = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
            writeString(output, ViaBedrock.IMPL_VERSION);
            output.writeInt(ZIP_FORMAT_VERSION);
            output.writeInt(RESOURCE_FORMAT_VERSION);
            writeString(output, CONVERSION_VERSION);
            for (ResourcePack pack : packs) {
                writeString(output, pack.key().toString());
                final List<String> paths = new ArrayList<>(pack.content().getFilesDeep("", ""));
                paths.sort(String::compareTo);
                output.writeInt(paths.size());
                for (String path : paths) {
                    writeString(output, path);
                    final byte[] bytes = pack.content().get(path);
                    output.writeInt(bytes.length);
                    output.write(bytes);
                }
            }
        } catch (final IOException e) {
            throw new CompletionException(e);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void writeString(final DataOutputStream output, final String value) throws IOException {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private static MessageDigest digest(final String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(algorithm + " is not available", e);
        }
    }

    private static void writeAtomically(final Path path, final byte[] bytes) throws IOException {
        final Path temporary = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".tmp");
        try {
            Files.write(temporary, bytes);
            moveAtomically(temporary, path);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void moveAtomically(final Path source, final Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (final AtomicMoveNotSupportedException ignored) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void touch(final Path path) {
        try {
            Files.setLastModifiedTime(path, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (final IOException ignored) {
        }
    }

    private static void evictLeastRecentlyUsed(final Collection<Path> files, final long maxBytes, final Set<Path> retained, final long keepModifiedSince) {
        final List<CacheFile> entries = files.stream().map(CacheFile::of).sorted(Comparator.comparingLong(CacheFile::modified)).toList();
        long bytes = entries.stream().mapToLong(CacheFile::bytes).sum();
        for (final CacheFile entry : entries) {
            if (bytes <= maxBytes) {
                break;
            }
            if (entry.modified() < keepModifiedSince && !retained.contains(entry.path())) {
                try {
                    Files.deleteIfExists(entry.path());
                    bytes -= entry.bytes();
                } catch (final IOException | RuntimeException ignored) {
                }
            }
        }
    }

    public record Pack(Path path, byte[] bytes, long size, String sha1, UUID id, Map<String, Object> converterData, Map<String, String> convertedSounds) {

        public Pack {
            converterData = Map.copyOf(converterData);
            convertedSounds = Map.copyOf(convertedSounds);
        }

    }

    private record CacheFile(Path path, long bytes, long modified) {

        private static CacheFile of(final Path path) {
            try {
                return new CacheFile(path, Files.size(path), Files.getLastModifiedTime(path).toMillis());
            } catch (final IOException missing) {
                return new CacheFile(path, 0L, Long.MAX_VALUE);
            }
        }

    }

}
