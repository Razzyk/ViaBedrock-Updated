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
package net.raphimc.viabedrock.api.resourcepack.content;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

public class ZipContent extends InMemoryContent {

    private static final int MAX_ENTRY_BYTES = Integer.MAX_VALUE - 8;
    private static final long MAX_TOTAL_UNCOMPRESSED_BYTES = 1024L * 1024L * 1024L; // 1 GiB

    public ZipContent(final byte[] zipData) throws IOException {
        try {
            this.readWithZipInputStream(zipData);
        } catch (final ZipException e) {
            // ZipInputStream rejects valid Bedrock ZIPs that have STORED entries with data descriptors; fall back to central-directory ZipFile.
            this.content.clear();
            this.readWithZipFile(zipData);
        }
    }

    private void readWithZipInputStream(final byte[] zipData) throws IOException {
        long totalBytes = 0L;
        try (ZipInputStream zipInputStream = new ZipInputStream(new ByteArrayInputStream(zipData))) {
            ZipEntry zipEntry;
            while ((zipEntry = zipInputStream.getNextEntry()) != null) {
                if (!zipEntry.isDirectory()) {
                    final String normalized = normalizeEntryPath(zipEntry.getName());
                    if (!normalized.isEmpty()) {
                        final long declaredSize = zipEntry.getSize();
                        if (declaredSize > MAX_ENTRY_BYTES || (declaredSize >= 0L && totalBytes + declaredSize > MAX_TOTAL_UNCOMPRESSED_BYTES)) {
                            throw new ZipException("Resource pack entry size exceeds limit: " + normalized);
                        }
                        final long limit = declaredSize >= 0L ? Math.min(declaredSize, MAX_TOTAL_UNCOMPRESSED_BYTES - totalBytes) : (MAX_TOTAL_UNCOMPRESSED_BYTES - totalBytes);
                        final byte[] entryBytes = readBounded(zipInputStream, limit);
                        if (declaredSize >= 0L && entryBytes.length != declaredSize) {
                            throw new ZipException("ZIP entry size mismatch for " + normalized);
                        }
                        totalBytes += entryBytes.length;
                        this.content.put(normalized, entryBytes);
                    }
                }
            }
        }
    }

    private void readWithZipFile(final byte[] zipData) throws IOException {
        final Path tempFile = Files.createTempFile("viabedrock-pack-", ".zip");
        try {
            Files.write(tempFile, zipData);
            long totalBytes = 0L;
            try (ZipFile zipFile = new ZipFile(tempFile.toFile())) {
                final Enumeration<? extends ZipEntry> entries = zipFile.entries();
                while (entries.hasMoreElements()) {
                    final ZipEntry zipEntry = entries.nextElement();
                    if (!zipEntry.isDirectory()) {
                        final String normalized = normalizeEntryPath(zipEntry.getName());
                        if (!normalized.isEmpty()) {
                            final long declaredSize = zipEntry.getSize();
                            if (declaredSize < 0L || declaredSize > MAX_ENTRY_BYTES || totalBytes + declaredSize > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                throw new ZipException("Resource pack entry size invalid or exceeds limit: " + normalized);
                            }
                            try (InputStream stream = zipFile.getInputStream(zipEntry)) {
                                final byte[] entryBytes = readBounded(stream, Math.min(declaredSize, MAX_TOTAL_UNCOMPRESSED_BYTES - totalBytes));
                                if (entryBytes.length != declaredSize) {
                                    throw new ZipException("ZIP entry size mismatch for " + normalized);
                                }
                                totalBytes += entryBytes.length;
                                this.content.put(normalized, entryBytes);
                            }
                        }
                    }
                }
            }
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    private static byte[] readBounded(final InputStream input, final long maxBytes) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        long remaining = maxBytes;
        int read;
        while ((read = input.read(buffer)) != -1) {
            remaining -= read;
            if (remaining < 0L) {
                throw new IOException("Resource pack exceeds maximum uncompressed size limit");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static String normalizeEntryPath(final String rawName) {
        String name = rawName.replace('\\', '/');
        while (name.contains("//")) {
            name = name.replace("//", "/");
        }
        while (name.startsWith("./")) {
            name = name.substring(2);
        }
        while (name.startsWith("/")) {
            name = name.substring(1);
        }
        return name.endsWith("/") ? "" : name;
    }

}
