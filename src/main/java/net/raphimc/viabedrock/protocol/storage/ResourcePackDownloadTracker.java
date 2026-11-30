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

import com.viaversion.viaversion.api.connection.StorableObject;
import io.netty.util.concurrent.ScheduledFuture;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

public class ResourcePackDownloadTracker implements StorableObject {

    private static final long MAX_PACK_SIZE = 512L * 1024L * 1024L; // 512 MiB
    private static final long MAX_DOWNLOADED_BYTES = 1024L * 1024L * 1024L; // 1 GiB

    private final Map<String, Download> downloads = new HashMap<>();
    private final long maxDownloadedBytes;
    private long downloadedBytes;

    public ResourcePackDownloadTracker() {
        this(MAX_DOWNLOADED_BYTES);
    }

    ResourcePackDownloadTracker(final long maxDownloadedBytes) {
        this.maxDownloadedBytes = maxDownloadedBytes;
    }

    public Download add(final String key, final long size, final long chunkSize, final byte[] hash) {
        if (size <= 0L || size > MAX_PACK_SIZE || chunkSize <= 0L) {
            throw new IllegalArgumentException("Invalid resource pack size (" + size + ") or chunk size (" + chunkSize + ")");
        }
        final String normalizedKey = normalizeKey(key);
        final Download previous = this.downloads.remove(normalizedKey);
        if (previous != null) {
            previous.cancelRetryTask();
            this.release(previous.data.length);
        }
        this.reserve(size);
        final int chunkCount = Math.toIntExact((size - 1L) / chunkSize + 1L);
        final Download download = new Download(key, hash != null ? hash : new byte[0], chunkSize, new boolean[chunkCount], new byte[(int) size]);
        this.downloads.put(normalizedKey, download);
        return download;
    }

    public synchronized void reserve(final long bytes) {
        if (bytes < 0L || bytes > this.maxDownloadedBytes - this.downloadedBytes) {
            throw new IllegalStateException("Resource packs exceed the download limit of " + this.maxDownloadedBytes + " bytes");
        }
        this.downloadedBytes += bytes;
    }

    public synchronized void release(final long bytes) {
        this.downloadedBytes = Math.max(0L, this.downloadedBytes - Math.max(0L, bytes));
    }

    public Download get(final String key) {
        if (key == null) {
            return null;
        }
        final String normalizedKey = normalizeKey(key);
        final Download direct = this.downloads.get(normalizedKey);
        if (direct != null) {
            return direct;
        }
        final String uuidPrefix = extractUuidPrefix(normalizedKey);
        for (Map.Entry<String, Download> entry : this.downloads.entrySet()) {
            if (extractUuidPrefix(entry.getKey()).equals(uuidPrefix)) {
                return entry.getValue();
            }
        }
        return null;
    }

    public void remove(final String key) {
        if (key == null) {
            return;
        }
        final String normalizedKey = normalizeKey(key);
        final Download direct = this.downloads.remove(normalizedKey);
        if (direct != null) {
            direct.cancelRetryTask();
            return;
        }
        final String uuidPrefix = extractUuidPrefix(normalizedKey);
        final var iterator = this.downloads.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<String, Download> entry = iterator.next();
            if (extractUuidPrefix(entry.getKey()).equals(uuidPrefix)) {
                entry.getValue().cancelRetryTask();
                iterator.remove();
                return;
            }
        }
    }

    public void clear() {
        for (Download download : this.downloads.values()) {
            download.cancelRetryTask();
        }
        this.downloads.clear();
    }

    @Override
    public void onRemove() {
        this.clear();
    }

    private static String normalizeKey(final String key) {
        return key.trim().toLowerCase(Locale.ROOT);
    }

    private static String extractUuidPrefix(final String normalizedKey) {
        final int underscore = normalizedKey.indexOf('_');
        return underscore >= 0 ? normalizedKey.substring(0, underscore) : normalizedKey;
    }

    public static final class Download {

        private final String wireKey;
        private final byte[] hash;
        private final long chunkSize;
        private final boolean[] receivedChunks;
        private final byte[] data;
        private int retryCount;
        private ScheduledFuture<?> retryTask;

        public Download(final String wireKey, final byte[] hash, final long chunkSize, final boolean[] receivedChunks, final byte[] data) {
            this.wireKey = wireKey;
            this.hash = hash;
            this.chunkSize = chunkSize;
            this.receivedChunks = receivedChunks;
            this.data = data;
        }

        public String wireKey() {
            return this.wireKey;
        }

        public byte[] hash() {
            return this.hash;
        }

        public long chunkSize() {
            return this.chunkSize;
        }

        public boolean[] receivedChunks() {
            return this.receivedChunks;
        }

        public byte[] data() {
            return this.data;
        }

        public long nextPendingChunk() {
            for (int i = 0; i < this.receivedChunks.length; i++) {
                if (!this.receivedChunks[i]) {
                    return i;
                }
            }
            return -1L;
        }

        public int incrementRetryCount() {
            return ++this.retryCount;
        }

        public void setRetryTask(final ScheduledFuture<?> retryTask) {
            this.cancelRetryTask();
            this.retryTask = retryTask;
        }

        public void cancelRetryTask() {
            if (this.retryTask != null) {
                this.retryTask.cancel(false);
                this.retryTask = null;
            }
        }

        public ResourcePack processDataChunk(final long chunk, final byte[] data) {
            if (chunk < 0L || chunk >= this.receivedChunks.length) {
                throw new IllegalStateException("Received out of bounds chunk " + chunk + " (total " + this.receivedChunks.length + ")");
            }
            final int chunkIndex = (int) chunk;
            if (this.receivedChunks[chunkIndex]) {
                return null;
            }
            final int offset = Math.toIntExact(chunk * this.chunkSize);
            final int expectedSize = (int) Math.min(this.chunkSize, this.data.length - offset);
            if (data.length != expectedSize) {
                throw new IllegalStateException("Received invalid resource pack chunk size for chunk " + chunk + ": expected " + expectedSize + ", got " + data.length);
            }

            System.arraycopy(data, 0, this.data, offset, data.length);
            this.receivedChunks[chunkIndex] = true;
            this.retryCount = 0;
            if (this.hasReceivedAllChunks()) {
                this.cancelRetryTask();
                try {
                    final MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
                    final byte[] digest = sha256.digest(this.data);
                    if (!this.matchesExpectedHash(digest)) {
                        throw new IllegalStateException("Hash mismatch");
                    }
                } catch (final Throwable e) {
                    throw new RuntimeException("Failed to verify data hash", e);
                }
                try {
                    return new ResourcePack(new ZipContent(this.data));
                } catch (final Throwable e) {
                    throw new RuntimeException("Failed to parse resource pack data", e);
                }
            } else {
                return null;
            }
        }

        private boolean matchesExpectedHash(final byte[] sha256Digest) {
            if (this.hash.length == 0) {
                return true;
            }
            if (this.hash.length == 32) {
                return Arrays.equals(sha256Digest, this.hash);
            }
            if (this.hash.length == 64) {
                final String expectedHex = new String(this.hash, StandardCharsets.US_ASCII);
                return HexFormat.of().formatHex(sha256Digest).equalsIgnoreCase(expectedHex);
            }
            return Arrays.equals(sha256Digest, this.hash);
        }

        private boolean hasReceivedAllChunks() {
            for (boolean receivedChunk : this.receivedChunks) {
                if (!receivedChunk) {
                    return false;
                }
            }
            return true;
        }

    }

}
