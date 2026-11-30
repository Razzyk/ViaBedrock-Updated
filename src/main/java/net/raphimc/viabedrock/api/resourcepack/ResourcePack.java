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
package net.raphimc.viabedrock.api.resourcepack;

import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.api.resourcepack.content.SubpackContent;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

public class ResourcePack {

    private static final byte[] CONTENTS_JSON_ENCRYPTION_VERSION = new byte[]{(byte) 0x00, (byte) 0x00, (byte) 0x00, (byte) 0x00};
    private static final byte[] CONTENTS_JSON_ENCRYPTION_MAGIC = new byte[]{(byte) 0xFC, (byte) 0xB9, (byte) 0xCF, (byte) 0x9B};
    private static final Set<String> UNENCRYPTED_FILES = Set.of("manifest.json", "pack_manifest.json", "pack_icon.png", "pack_icon.jpg", "README.txt");

    private final Key key;
    private final String name;
    private final Content content;
    private final List<Key> dependencies;
    private final Set<String> subpacks;

    public ResourcePack(Content content) {
        try {
            if (!content.contains("manifest.json") && !content.contains("pack_manifest.json")) {
                // CDN packs are allowed to contain a single .zip/.mcpack file at the root (ignoring macOS metadata)
                final List<String> files = content.getFilesDeep("", "").stream()
                    .filter(path -> !isArchiveMetadata(path))
                    .toList();
                if (files.size() == 1 && (files.get(0).endsWith(".zip") || files.get(0).endsWith(".mcpack"))) {
                    content = new ZipContent(content.get(files.get(0)));
                }
            }
            if (!content.contains("manifest.json") && !content.contains("pack_manifest.json")) {
                content = unwrapDirectory(content);
            }
            if (!content.contains("manifest.json") && !content.contains("pack_manifest.json")) {
                throw new IllegalStateException("Missing manifest.json");
            }
            final JsonObject manifestJson = content.contains("manifest.json") ? content.getJson("manifest.json") : content.getJson("pack_manifest.json");
            if (manifestJson == null || !manifestJson.has("header") || !manifestJson.get("header").isJsonObject()) {
                throw new IllegalStateException("Invalid manifest.json");
            }
            if (manifestJson.has("format_version") && manifestJson.get("format_version").isJsonPrimitive()) {
                final int formatVersion = manifestJson.get("format_version").getAsInt();
                if (formatVersion < 1 || formatVersion > 4) {
                    throw new IllegalStateException("Unsupported format version: " + formatVersion);
                }
            }
            final JsonObject headerObj = manifestJson.getAsJsonObject("header");
            final UUID id = UUID.fromString(headerObj.get("uuid").getAsString().trim());
            final String version = headerObj.has("version") ? versionString(headerObj.get("version")) : "0.0.0";
            this.key = new Key(id, version);
            this.name = headerObj.has("name") && headerObj.get("name").isJsonPrimitive() ? headerObj.get("name").getAsString() : id.toString();
            final List<Key> dependencies = new ArrayList<>();
            if (manifestJson.get("dependencies") instanceof JsonArray entries) {
                for (JsonElement entry : entries) {
                    if (entry instanceof JsonObject dependency && dependency.has("uuid") && dependency.has("version")) {
                        try {
                            dependencies.add(new Key(UUID.fromString(dependency.get("uuid").getAsString().trim()), versionString(dependency.get("version"))));
                        } catch (final RuntimeException e) {
                            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Ignoring invalid dependency entry in pack " + this.key, e);
                        }
                    }
                }
            }
            this.dependencies = List.copyOf(dependencies);
            this.subpacks = parseSubpacks(manifestJson);
            /*if (formatVersion >= 2) { // Technically needed, but not feasible to implement currently
             *     final Semver minEngineVersion;
             *     if (formatVersion >= 3) {
             *         minEngineVersion = new Semver(headerObj.get("min_engine_version").getAsString());
             *     } else {
             *         minEngineVersion = new Semver(StreamSupport.stream(headerObj.getAsJsonArray("min_engine_version").spliterator(), false).map(JsonElement::getAsString).collect(Collectors.joining(".")));
             *     }
             *     if (minEngineVersion.isGreaterThan(ProtocolConstants.BEDROCK_VERSION_NAME)) {
             *         throw new RuntimeException("Resource pack requires a newer game version: " + minEngineVersion + " > " + ProtocolConstants.BEDROCK_VERSION_NAME);
             *     }
             * }*/
            this.content = content;
        } catch (final Throwable e) {
            throw new RuntimeException("Failed to parse resource pack", e);
        }
    }

    private ResourcePack(final ResourcePack source, final Content content) {
        this.key = source.key;
        this.name = source.name;
        this.dependencies = source.dependencies;
        this.subpacks = source.subpacks;
        this.content = content;
    }

    private static Set<String> parseSubpacks(final JsonObject manifestJson) {
        if (!(manifestJson.get("subpacks") instanceof JsonArray entries)) {
            return Set.of();
        }
        final Set<String> subpacks = new HashSet<>();
        for (JsonElement entry : entries) {
            if (entry instanceof JsonObject subpack && subpack.has("folder_name") && subpack.get("folder_name").isJsonPrimitive()) {
                final String folder = subpack.get("folder_name").getAsString().trim();
                if (!folder.isEmpty()) {
                    subpacks.add(folder);
                }
            }
        }
        return Set.copyOf(subpacks);
    }

    private static String versionString(final JsonElement version) {
        if (version instanceof JsonArray parts) {
            return StreamSupport.stream(parts.spliterator(), false).map(JsonElement::getAsString).collect(Collectors.joining("."));
        }
        if (version instanceof JsonObject semver && semver.has("major") && semver.has("minor") && semver.has("patch")) {
            final StringBuilder result = new StringBuilder()
                .append(semver.get("major").getAsInt()).append('.')
                .append(semver.get("minor").getAsInt()).append('.')
                .append(semver.get("patch").getAsInt());
            if (semver.has("preRelease")) {
                result.append('-').append(semver.get("preRelease").getAsString());
            }
            if (semver.has("buildMeta")) {
                result.append('+').append(semver.get("buildMeta").getAsString());
            }
            return result.toString();
        }
        return version.getAsString();
    }

    private static boolean isArchiveMetadata(final String path) {
        return path.startsWith("__MACOSX/") || path.equals(".DS_Store") || path.endsWith("/.DS_Store");
    }

    private static Content unwrapDirectory(final Content original) {
        final List<String> files = original.getFilesDeep("", "");
        if (files.isEmpty()) {
            return original;
        }
        String bestManifest = null;
        int bestDepth = Integer.MAX_VALUE;
        for (String path : files) {
            if (isArchiveMetadata(path) || path.contains("subpacks/")) {
                continue;
            }
            if (path.endsWith("/manifest.json") || path.endsWith("/pack_manifest.json")) {
                final int depth = (int) path.chars().filter(c -> c == '/').count();
                if (depth < bestDepth || (depth == bestDepth && path.endsWith("/manifest.json") && (bestManifest == null || !bestManifest.endsWith("/manifest.json")))) {
                    bestDepth = depth;
                    bestManifest = path;
                }
            }
        }
        if (bestManifest == null) {
            return original;
        }
        final String prefix = bestManifest.substring(0, bestManifest.lastIndexOf('/') + 1);
        final Content normalized = new InMemoryContent();
        for (String file : files) {
            if (file.startsWith(prefix)) {
                final String stripped = file.substring(prefix.length());
                if (!stripped.isEmpty()) {
                    normalized.copyFrom(original, file, stripped);
                }
            }
        }
        return normalized;
    }

    public boolean hasSubpack(final String subpackName) {
        return subpackName == null
            || subpackName.isEmpty()
            || this.subpacks.contains(subpackName)
            || !this.content.getFilesDeep("subpacks/" + subpackName + "/", "").isEmpty();
    }

    public boolean hasSubpacks() {
        return !this.subpacks.isEmpty();
    }

    public ResourcePack selectSubpack(final String name) {
        final String effective = this.hasSubpack(name) ? (name == null ? "" : name) : "";
        if (effective.isEmpty() && !this.hasSubpacks()) {
            return this;
        }
        return new ResourcePack(this, new SubpackContent(this.content, effective));
    }

    public List<Key> dependencies() {
        return this.dependencies;
    }

    public void decryptContent(final byte[] contentKey, final String expectedContentId) {
        try {
            if (contentKey == null || (contentKey.length != 16 && contentKey.length != 24 && contentKey.length != 32)) {
                throw new IllegalArgumentException("Invalid AES content key length: " + (contentKey == null ? 0 : contentKey.length));
            }
            if (this.isEncryptedContentsFile("contents.json")) {
                this.decryptContentsFile("contents.json", "", contentKey, expectedContentId);
            }
            for (String path : this.content.getFilesDeep("subpacks/", "/contents.json")) {
                if (this.isEncryptedContentsFile(path)) {
                    final String prefix = path.substring(0, path.length() - "contents.json".length());
                    try {
                        this.decryptContentsFile(path, prefix, contentKey, expectedContentId);
                    } catch (final Throwable e) {
                        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to decrypt subpack contents file " + path + " in pack " + this.key, e);
                    }
                }
            }
        } catch (final Throwable e) {
            throw new RuntimeException("Failed to decrypt content", e);
        }
    }

    private void decryptContentsFile(final String contentsPath, final String pathPrefix, final byte[] contentKey, final String expectedContentId) throws Exception {
        final byte[] raw = this.content.get(contentsPath);
        if (raw == null || raw.length < 256) {
            throw new IllegalStateException("Missing or truncated " + contentsPath);
        }
        final DataInputStream contents = new DataInputStream(new ByteArrayInputStream(raw));
        contents.mark(256);
        final byte[] version = contents.readNBytes(4); // version
        if (!Arrays.equals(version, CONTENTS_JSON_ENCRYPTION_VERSION)) {
            throw new IllegalStateException(contentsPath + " version mismatch: " + Arrays.toString(version) + " != " + Arrays.toString(CONTENTS_JSON_ENCRYPTION_VERSION));
        }
        final byte[] magic = contents.readNBytes(4); // magic
        if (!Arrays.equals(magic, CONTENTS_JSON_ENCRYPTION_MAGIC)) {
            throw new IllegalStateException(contentsPath + " magic mismatch: " + Arrays.toString(magic) + " != " + Arrays.toString(CONTENTS_JSON_ENCRYPTION_MAGIC));
        }
        contents.skipNBytes(8); // ?
        final int idLen = contents.readUnsignedByte();
        final String contentId = new String(contents.readNBytes(idLen), StandardCharsets.UTF_8); // content id
        if (expectedContentId != null && !expectedContentId.isEmpty()
            && !contentId.equalsIgnoreCase(expectedContentId)
            && !contentId.equalsIgnoreCase(this.key.id().toString())) {
            throw new IllegalStateException(contentsPath + " content id mismatch: " + contentId + " != " + expectedContentId);
        }
        contents.reset();
        contents.skipNBytes(256); // header
        final Cipher aesCfb8 = Cipher.getInstance("AES/CFB8/NoPadding");
        aesCfb8.init(Cipher.DECRYPT_MODE, new SecretKeySpec(contentKey, "AES"), new IvParameterSpec(Arrays.copyOf(contentKey, 16)));
        final byte[] decryptedContents = aesCfb8.doFinal(contents.readAllBytes());
        final JsonObject contentsJson = Content.parseJsonObject(new String(decryptedContents, StandardCharsets.UTF_8));
        if (contentsJson == null || !contentsJson.has("content") || !contentsJson.get("content").isJsonArray()) {
            throw new IllegalStateException("Invalid decrypted " + contentsPath);
        }
        this.content.put(contentsPath, decryptedContents);

        final JsonArray contentArray = contentsJson.getAsJsonArray("content");
        for (JsonElement element : contentArray) {
            if (!element.isJsonObject()) {
                continue;
            }
            final JsonObject contentItem = element.getAsJsonObject();
            if (!contentItem.has("key") || contentItem.get("key").isJsonNull() || !contentItem.get("key").isJsonPrimitive()) {
                continue;
            }
            final String keyString = contentItem.get("key").getAsString();
            if (keyString.isEmpty()) {
                continue;
            }
            if (!contentItem.has("path") || !contentItem.get("path").isJsonPrimitive()) {
                continue;
            }
            String relativePath = contentItem.get("path").getAsString().replace('\\', '/');
            while (relativePath.startsWith("./")) {
                relativePath = relativePath.substring(2);
            }
            while (relativePath.startsWith("/")) {
                relativePath = relativePath.substring(1);
            }
            if (relativePath.isEmpty() || UNENCRYPTED_FILES.contains(relativePath)) {
                continue;
            }
            final String fullPath = pathPrefix + relativePath;
            if (!this.content.contains(fullPath)) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Missing resource pack file: " + fullPath);
                continue;
            }

            final byte[] key = keyString.getBytes(StandardCharsets.ISO_8859_1);
            if (key.length != 16 && key.length != 24 && key.length != 32) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Skipping file with invalid AES key length (" + key.length + "): " + fullPath);
                continue;
            }
            aesCfb8.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(Arrays.copyOf(key, 16)));
            this.content.put(fullPath, aesCfb8.doFinal(this.content.get(fullPath)));
        }
    }

    public boolean isContentEncrypted() {
        if (this.isEncryptedContentsFile("contents.json")) {
            return true;
        }
        for (String path : this.content.getFilesDeep("subpacks/", "/contents.json")) {
            if (this.isEncryptedContentsFile(path)) {
                return true;
            }
        }
        return false;
    }

    private boolean isEncryptedContentsFile(final String path) {
        try {
            if (!this.content.contains(path)) {
                return false;
            }
            final byte[] raw = this.content.get(path);
            if (raw == null || raw.length < 256) {
                return false;
            }
            final DataInputStream contents = new DataInputStream(new ByteArrayInputStream(raw));
            final byte[] version = contents.readNBytes(4); // version
            if (!Arrays.equals(version, CONTENTS_JSON_ENCRYPTION_VERSION)) {
                return false;
            }
            final byte[] magic = contents.readNBytes(4); // magic
            return Arrays.equals(magic, CONTENTS_JSON_ENCRYPTION_MAGIC);
        } catch (final Throwable e) {
            return false;
        }
    }

    public Key key() {
        return this.key;
    }

    public UUID id() {
        return this.key.id();
    }

    public String version() {
        return this.key.version();
    }

    public String name() {
        return this.name;
    }

    public Content content() {
        return this.content;
    }

    public record Key(UUID id, String version) {

        public static Key fromString(final String s) {
            final String[] parts = s.split("_", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Invalid resource pack key: " + s);
            }
            return new Key(UUID.fromString(parts[0]), parts[1]);
        }

        @Override
        public String toString() {
            return this.id + "_" + this.version;
        }

    }

}
