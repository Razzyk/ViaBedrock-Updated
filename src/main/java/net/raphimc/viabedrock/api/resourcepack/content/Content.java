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

import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.libs.gson.JsonParser;
import com.viaversion.viaversion.libs.gson.stream.JsonReader;
import com.viaversion.viaversion.util.GsonUtil;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.util.JsonUtil;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.stream.Collectors;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public abstract class Content {

    private static final char UTF8_BOM = (char) 0xFEFF;

    private final Set<String> storedZipEntries = ConcurrentHashMap.newKeySet();
    private final Map<String, Map<String, String>> langCache = new ConcurrentHashMap<>();

    public abstract List<String> getFilesShallow(final String path, final String extension);

    public abstract List<String> getFilesDeep(final String path, final String extension);

    public String getFullPath(final String shortNamePath, final String... extensions) {
        if (this.contains(shortNamePath)) {
            return shortNamePath;
        }
        for (String extension : extensions) {
            final String path = shortNamePath + "." + extension;
            if (this.contains(path)) {
                return path;
            }
        }
        return null;
    }

    public abstract boolean contains(final String path);

    public abstract byte[] get(final String path);

    public final boolean put(final String path, final byte[] data) {
        final boolean replaced = this.putBytes(path, data);
        this.langCache.remove(path);
        this.storedZipEntries.remove(path);
        return replaced;
    }

    public final boolean putStored(final String path, final byte[] data) {
        final boolean replaced = this.putBytes(path, data);
        this.langCache.remove(path);
        this.storedZipEntries.add(path);
        return replaced;
    }

    public final boolean isStored(final String path) {
        return this.storedZipEntries.contains(path);
    }

    protected abstract boolean putBytes(final String path, final byte[] data);

    public String getString(final String path) {
        final byte[] bytes = this.get(path);
        if (bytes == null) {
            return null;
        }

        final String decoded = new String(bytes, StandardCharsets.UTF_8);
        return !decoded.isEmpty() && decoded.charAt(0) == UTF8_BOM ? decoded.substring(1) : decoded;
    }

    public boolean putString(final String path, final String string) {
        return this.put(path, string.getBytes(StandardCharsets.UTF_8));
    }

    public List<String> getLines(final String path) {
        final String string = this.getString(path);
        if (string == null) {
            return null;
        }

        return List.of(string.split("\\r?\\n"));
    }

    public boolean putLines(final String path, final List<String> lines) {
        return this.putString(path, String.join("\n", lines));
    }

    public Map<String, String> getLang(final String path) {
        return this.langCache.computeIfAbsent(path, k -> {
            final List<String> lines = this.getLines(k);
            if (lines == null) {
                return Map.of();
            }
            return Collections.unmodifiableMap(lines.stream()
                .map(line -> line.contains("##") ? line.substring(0, line.indexOf("##")) : line)
                .map(String::trim)
                .filter(line -> line.contains("="))
                .map(line -> line.split("=", 2))
                .filter(parts -> !parts[0].isEmpty())
                .collect(Collectors.toMap(parts -> parts[0], parts -> parts[1], (o, n) -> n)));
        });
    }

    public JsonObject getJson(final String path) {
        final String string = this.getString(path);
        if (string == null) {
            return null;
        }

        return parseJsonObject(string);
    }

    public static JsonObject parseJsonObject(final String raw) {
        if (raw == null) {
            return null;
        }
        final String sanitized = sanitizeJson(raw).trim();
        if (sanitized.isEmpty()) {
            return null;
        }
        final JsonReader reader = new JsonReader(new StringReader(sanitized));
        reader.setLenient(true);
        final JsonElement element = JsonParser.parseReader(reader);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static String sanitizeJson(final String raw) {
        final String input = !raw.isEmpty() && raw.charAt(0) == UTF8_BOM ? raw.substring(1) : raw;
        final StringBuilder out = new StringBuilder(input.length());
        boolean inString = false;
        boolean escaped = false;
        final int len = input.length();
        int i = 0;
        while (i < len) {
            final char c = input.charAt(i);
            if (inString) {
                out.append(c);
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                i++;
                continue;
            }
            if (c == '"') {
                inString = true;
                out.append(c);
                i++;
            } else if (c == '/' && i + 1 < len && input.charAt(i + 1) == '/') {
                i += 2;
                while (i < len && input.charAt(i) != '\n' && input.charAt(i) != '\r') {
                    i++;
                }
                if (i < len) {
                    out.append(input.charAt(i));
                    i++;
                }
            } else if (c == '/' && i + 1 < len && input.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < len && !(input.charAt(i) == '*' && input.charAt(i + 1) == '/')) {
                    i++;
                }
                i += 2;
            } else {
                out.append(c);
                i++;
            }
        }
        return stripTrailingCommas(out.toString());
    }

    private static String stripTrailingCommas(final String input) {
        final StringBuilder out = new StringBuilder(input.length());
        boolean inString = false;
        boolean escaped = false;
        final int len = input.length();
        for (int i = 0; i < len; i++) {
            final char c = input.charAt(i);
            if (inString) {
                out.append(c);
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
                out.append(c);
            } else if (c == ',') {
                int j = i + 1;
                while (j < len && Character.isWhitespace(input.charAt(j))) {
                    j++;
                }
                if (j < len && (input.charAt(j) == '}' || input.charAt(j) == ']')) {
                    continue;
                }
                out.append(c);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    public JsonObject getSortedJson(final String path) {
        return JsonUtil.sort(this.getJson(path), Comparator.naturalOrder());
    }

    public boolean putJson(final String path, final JsonObject json) {
        return this.putString(path, GsonUtil.getGson().toJson(json));
    }

    public LazyImage getShortnameImage(final String path) {
        return this.getImage(this.getFullPath(path, "png", "tga", "jpg"));
    }

    public LazyImage getImage(final String path) {
        if (path == null) {
            return null;
        }
        final byte[] bytes = this.get(path);
        if (bytes == null) {
            return null;
        }

        final boolean isPng = bytes.length > 8 && bytes[0] == (byte) 0x89 && bytes[1] == (byte) 0x50 && bytes[2] == (byte) 0x4E && bytes[3] == (byte) 0x47 && bytes[4] == (byte) 0x0D && bytes[5] == (byte) 0x0A && bytes[6] == (byte) 0x1A && bytes[7] == (byte) 0x0A;
        final boolean isJpg = bytes.length > 2 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8 && bytes[2] == (byte) 0xFF;
        if (isPng) {
            return new LazyImage(bytes, "png");
        }
        if (isJpg) {
            return new LazyImage(bytes, "jpg");
        }
        if (path.toLowerCase(Locale.ROOT).endsWith(".tga") && bytes.length >= 18) {
            return new LazyImage(bytes, "tga");
        }
        return null;
    }

    public boolean putPngImage(final String path, final LazyImage image) {
        if (image == null) {
            return false;
        }
        final byte[] pngBytes = image.getPngBytes();
        if (pngBytes == null) {
            return false;
        }
        return this.put(path, pngBytes);
    }

    public boolean tryPutPngImage(final String path, final LazyImage image) {
        if (image == null) {
            return false;
        }
        final byte[] pngBytes = image.getPngBytes();
        if (pngBytes == null) {
            return false;
        }
        this.put(path, pngBytes);
        return true;
    }

    public boolean putPngImage(final String path, final BufferedImage image) {
        if (image == null) {
            return false;
        }
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(baos)) {
            ImageIO.write(image, "png", output);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        return this.put(path, baos.toByteArray());
    }

    public void putAll(final Content content) {
        if (content == null) {
            return;
        }
        for (String path : content.getFilesDeep("", "")) {
            this.copyFrom(content, path, path);
        }
    }

    public void copyFrom(final Content content, final String sourcePath, final String targetPath) {
        final byte[] data = content.get(sourcePath);
        if (data != null) {
            if (content.isStored(sourcePath)) {
                this.putStored(targetPath, data);
            } else {
                this.put(targetPath, data);
            }
        }
    }

    public byte[] toZip() throws IOException {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream(4 * 1024 * 1024);
        this.writeZip(baos);
        return baos.toByteArray();
    }

    public void writeZip(final OutputStream outputStream) throws IOException {
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(outputStream)) {
            zipOutputStream.setLevel(Deflater.BEST_SPEED);
            final Set<String> uniquePaths = new TreeSet<>(this.getFilesDeep("", ""));
            for (String path : uniquePaths) {
                if (path == null || path.isEmpty()) {
                    continue;
                }
                final byte[] data = this.get(path);
                if (data == null) {
                    continue;
                }
                final ZipEntry entry = new ZipEntry(path);
                entry.setTime(0L);
                if (this.isStored(path) || isPrecompressedMedia(path)) {
                    final CRC32 crc = new CRC32();
                    crc.update(data);
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(data.length);
                    entry.setCompressedSize(data.length);
                    entry.setCrc(crc.getValue());
                }
                zipOutputStream.putNextEntry(entry);
                zipOutputStream.write(data);
                zipOutputStream.closeEntry();
            }
        }
    }

    private static boolean isPrecompressedMedia(final String path) {
        final String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".ogg");
    }

    public static class LazyImage {

        private final byte[] bytes;
        private final String format;
        private BufferedImage image;
        private boolean decoded;

        public LazyImage(final byte[] bytes, final String format) {
            this.bytes = bytes;
            this.format = format;
        }

        public BufferedImage getImage() {
            if (!this.decoded) {
                this.decoded = true;
                this.image = readImageSafe(this.bytes, this.format);
            }
            return this.image;
        }

        public byte[] getPngBytes() {
            return this.getPngBytes(false);
        }

        public byte[] getPngBytes(final boolean forceWrite) {
            if (this.format.equals("png") && !forceWrite) {
                return this.bytes;
            } else {
                final BufferedImage buffered = this.getImage();
                if (buffered == null) {
                    return null;
                }
                final ByteArrayOutputStream baos = new ByteArrayOutputStream();
                try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(baos)) {
                    ImageIO.write(buffered, "png", output);
                } catch (final IOException e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to encode resource pack image to PNG", e);
                    return null;
                }
                return baos.toByteArray();
            }
        }

        private static BufferedImage readImageSafe(final byte[] raw, final String format) {
            if ("tga".equals(format)) {
                try {
                    return TgaImage.decode(raw);
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Skipping unreadable resource pack TGA image: " + e.getMessage());
                    return null;
                }
            }
            try {
                return readBufferedImage(raw);
            } catch (final Throwable e) {
                if ("png".equals(format)) {
                    try {
                        final byte[] repaired = PngZlibChecksum.repair(raw);
                        if (repaired != null) {
                            return readBufferedImage(repaired);
                        }
                    } catch (final Throwable ignored) {
                    }
                }
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Skipping unreadable resource pack image (" + format + "): " + e.getMessage());
                return null;
            }
        }

        private static BufferedImage readBufferedImage(final byte[] raw) throws IOException {
            try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(raw))) {
                final Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    return null;
                }
                final ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    final int width = reader.getWidth(0);
                    final int height = reader.getHeight(0);
                    ImageDecodingLimit.require(width, height);
                    return reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
        }

    }

}
