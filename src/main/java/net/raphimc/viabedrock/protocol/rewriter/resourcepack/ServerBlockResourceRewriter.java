/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2026 RK_01/RaphiMC and contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package net.raphimc.viabedrock.protocol.rewriter.resourcepack;

import com.viaversion.nbt.tag.ByteTag;
import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.NumberTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.nbt.tag.Tag;
import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.model.BlockProperties;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Projects server-defined full cubes onto unused Java note-block states and supplies their textures. */
public final class ServerBlockResourceRewriter {

    private static final List<String> FACES = List.of("down", "up", "north", "south", "west", "east");
    private static final Pattern STATE_COMPARISON = Pattern.compile(
        "(?:q|query)\\.block_state\\(\\s*['\"]([^'\"]+)['\"]\\s*\\)\\s*(==|!=)\\s*(['\"]?)([\\w:.-]+)\\3");

    public static Pack compile(final ResourcePackStorage storage, final BlockProperties[] definitions,
                               final Map<Integer, BlockState> serverStates) {
        final Map<BlockState, Integer> javaStates = BedrockProtocol.MAPPINGS.getJavaBlockStates();
        final Set<BlockState> occupied = new HashSet<>(BedrockProtocol.MAPPINGS.getBedrockToJavaBlockStates().values());
        final var notes = javaStates.entrySet().stream()
            .filter(entry -> entry.getKey().namespacedIdentifier().equals("minecraft:note_block"))
            .sorted(Map.Entry.comparingByValue()).toList();
        final var available = notes.stream()
            .filter(entry -> !occupied.contains(entry.getKey()) && !entry.getKey().hasProperty("instrument", "harp"))
            .iterator();
        final Map<String, CompoundTag> registered = new HashMap<>();
        for (BlockProperties definition : definitions) {
            registered.putIfAbsent(Key.namespaced(definition.name().toLowerCase(Locale.ROOT)), definition.properties());
        }

        final Map<String, String> texturePaths = new HashMap<>();
        final Map<String, JsonElement> legacyTextures = new HashMap<>();
        for (ResourcePack pack : storage.getPackStackBottomToTop()) {
            try {
                final JsonObject atlas = pack.content().getJson("textures/terrain_texture.json");
                if (atlas != null && atlas.get("texture_data") instanceof JsonObject entries) {
                    for (Map.Entry<String, JsonElement> entry : entries.entrySet()) {
                        if (entry.getValue() instanceof JsonObject definition) {
                            final String path = texturePath(definition.get("textures"));
                            if (path != null) {
                                texturePaths.put(entry.getKey(), path);
                            }
                        }
                    }
                }
                final JsonObject blocks = pack.content().getJson("blocks.json");
                if (blocks != null) {
                    for (Map.Entry<String, JsonElement> entry : blocks.entrySet()) {
                        if (entry.getValue() instanceof JsonObject definition && definition.has("textures")) {
                            legacyTextures.put(Key.namespaced(entry.getKey()), definition.get("textures"));
                        }
                    }
                }
            } catch (final RuntimeException e) {
                ViaBedrock.getPlatform().getLogger().fine("Skipping malformed block textures in " + pack.key());
            }
        }

        final Content content = new InMemoryContent();
        final Map<List<String>, Integer> models = new HashMap<>();
        final Map<Integer, Integer> mappings = new LinkedHashMap<>();
        final Map<String, String> sprites = new HashMap<>();
        final var orderedStates = serverStates.entrySet().stream()
            .sorted(Comparator.comparing(entry -> entry.getValue().toBlockStateString())).toList();
        for (Map.Entry<Integer, BlockState> entry : orderedStates) {
            final BlockState state = entry.getValue();
            final CompoundTag properties = registered.get(state.namespacedIdentifier());
            if (properties == null) {
                continue;
            }
            final List<String> faces = faces(properties, state, legacyTextures.get(state.namespacedIdentifier()));
            if (faces == null) {
                continue;
            }
            final List<String> resolved = new ArrayList<>(FACES.size());
            for (String texture : faces) {
                final String path = texturePaths.getOrDefault(texture, texture);
                resolved.add(sprites.computeIfAbsent(path, key -> exportTexture(storage, content, key, sprites.size())));
            }
            if (resolved.contains(null)) {
                continue;
            }
            Integer carrier = models.get(resolved);
            if (carrier == null) {
                if (!available.hasNext()) {
                    continue;
                }
                carrier = available.next().getValue();
                models.put(List.copyOf(resolved), carrier);
                final JsonObject model = new JsonObject();
                model.addProperty("parent", "minecraft:block/cube");
                final JsonObject textures = new JsonObject();
                for (int i = 0; i < FACES.size(); i++) {
                    textures.addProperty(FACES.get(i), resolved.get(i));
                }
                textures.addProperty("particle", resolved.get(2));
                model.add("textures", textures);
                content.putJson("assets/viabedrock/models/block/server/" + carrier + ".json", model);
            }
            mappings.put(entry.getKey(), carrier);
        }
        if (mappings.isEmpty()) {
            return null;
        }

        final Set<Integer> assigned = new HashSet<>(mappings.values());
        final JsonObject variants = new JsonObject();
        for (Map.Entry<BlockState, Integer> note : notes) {
            final String state = note.getKey().toBlockStateString();
            variants.add(state.substring(state.indexOf('[') + 1, state.length() - 1), model(assigned.contains(note.getValue())
                ? "viabedrock:block/server/" + note.getValue() : "minecraft:block/note_block"));
        }
        final JsonObject blockStates = new JsonObject();
        blockStates.add("variants", variants);
        content.putJson("assets/minecraft/blockstates/note_block.json", blockStates);
        content.putJson("pack.mcmeta", ResourcePackRewriter.createPackManifest());
        try {
            return new Pack(content.toZip(), Map.copyOf(mappings));
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> faces(final CompoundTag properties, final BlockState state, final JsonElement legacy) {
        final CompoundTag components = new CompoundTag();
        merge(components, properties.getCompoundTag("components"));
        final var permutations = properties.getListTag("permutations", CompoundTag.class);
        if (permutations != null) {
            for (CompoundTag permutation : permutations) {
                final Boolean matches = matches(permutation.getString("condition", ""), state);
                if (matches == null) {
                    return null;
                }
                if (matches) {
                    merge(components, permutation.getCompoundTag("components"));
                }
            }
        }

        final Tag geometry = components.get("minecraft:geometry");
        final String geometryName = geometry instanceof StringTag value ? value.getValue()
            : geometry instanceof CompoundTag value ? value.getString("identifier", "") : "";
        if (!geometryName.isEmpty() && !Set.of("minecraft:geometry.full_block", "geometry.full_block",
            "minecraft:geometry.full_block_v1", "geometry.full_block_v1").contains(geometryName)) {
            return null;
        }
        if (components.contains("minecraft:transformation") || components.contains("minecraft:random_offset")
            || !fullCollision(components.get("minecraft:collision_box"))) {
            return null;
        }
        final CompoundTag instances = components.getCompoundTag("minecraft:material_instances");
        final CompoundTag materials = instances != null && instances.get("materials") instanceof CompoundTag nested ? nested : instances;
        final List<String> faces = new ArrayList<>(FACES.size());
        for (String face : FACES) {
            final boolean side = !face.equals("up") && !face.equals("down");
            String texture = null;
            if (materials != null) {
                CompoundTag material = materials.getCompoundTag(face);
                if (material == null && side) {
                    material = materials.getCompoundTag("side");
                }
                if (material == null) {
                    material = materials.getCompoundTag("*");
                }
                if (material != null) {
                    final String method = material.getString("render_method", "opaque");
                    if (!method.equals("opaque") && !method.equals("opaque_to_opaque")) {
                        return null;
                    }
                    texture = material.getString("texture");
                }
            }
            if (texture == null) {
                texture = legacyTexture(legacy, face, side);
            }
            if (texture == null || texture.isBlank()) {
                return null;
            }
            faces.add(texture);
        }
        return faces;
    }

    private static String legacyTexture(final JsonElement textures, final String face, final boolean side) {
        if (!(textures instanceof JsonObject faces)) {
            return texturePath(textures);
        }
        String texture = texturePath(faces.get(face));
        if (texture == null && side) {
            texture = texturePath(faces.get("side"));
        }
        if (texture == null) {
            texture = texturePath(faces.get("*"));
        }
        return texture != null ? texture : texturePath(faces.get("all"));
    }

    private static Boolean matches(final String condition, final BlockState state) {
        if (condition.isBlank() || condition.equals("true") || condition.equals("1")) {
            return true;
        }
        final var matcher = STATE_COMPARISON.matcher(condition.strip());
        if (!matcher.matches()) {
            return null;
        }
        final String value = state.properties().get(matcher.group(1));
        return value != null && (matcher.group(2).equals("==") == value.equals(matcher.group(4)));
    }

    private static boolean fullCollision(final Tag collision) {
        if (collision instanceof ByteTag value) {
            return value.asByte() != 0;
        }
        if (collision instanceof CompoundTag value) {
            if (value.contains("enabled") && !value.getBoolean("enabled")) {
                return false;
            }
            return vectorEquals(value, "origin", -8F, 0F, -8F) && vectorEquals(value, "size", 16F, 16F, 16F);
        }
        return collision == null;
    }

    private static boolean vectorEquals(final CompoundTag tag, final String key, final float x, final float y, final float z) {
        if (!tag.contains(key)) {
            return true;
        }
        final var list = tag.getListTag(key);
        return list != null && list.size() == 3 && list.get(0) instanceof NumberTag first && first.asFloat() == x
            && list.get(1) instanceof NumberTag second && second.asFloat() == y
            && list.get(2) instanceof NumberTag third && third.asFloat() == z;
    }

    private static void merge(final CompoundTag target, final CompoundTag source) {
        if (source != null) {
            for (Map.Entry<String, Tag> entry : source) {
                target.put(Key.namespaced(entry.getKey()), entry.getValue());
            }
        }
    }

    private static String texturePath(final JsonElement value) {
        if (value == null) {
            return null;
        }
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            return value.getAsString();
        }
        if (value.isJsonArray() && !value.getAsJsonArray().isEmpty()) {
            return texturePath(value.getAsJsonArray().get(0));
        }
        if (value instanceof JsonObject path) {
            return texturePath(path.get("path"));
        }
        return null;
    }

    private static String exportTexture(final ResourcePackStorage storage, final Content target, final String path, final int index) {
        for (ResourcePack pack : storage.getPackStackTopToBottom()) {
            final Content.LazyImage texture = pack.content().getShortnameImage(path);
            if (texture != null) {
                final String name = "block/server/texture_" + index;
                return target.tryPutPngImage("assets/viabedrock/textures/" + name + ".png", texture) ? "viabedrock:" + name : null;
            }
        }
        return null;
    }

    private static JsonObject model(final String model) {
        final JsonObject result = new JsonObject();
        result.addProperty("model", model);
        return result;
    }

    private ServerBlockResourceRewriter() {
    }

    public record Pack(byte[] archive, Map<Integer, Integer> mappings) {
    }

}
