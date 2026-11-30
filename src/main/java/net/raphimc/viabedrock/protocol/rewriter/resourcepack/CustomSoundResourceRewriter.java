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
package net.raphimc.viabedrock.protocol.rewriter.resourcepack;

import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.libs.gson.JsonPrimitive;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.api.resourcepack.definition.SoundDefinitions;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class CustomSoundResourceRewriter implements ResourcePackRewriter.Rewriter {

    @Override
    public void submitTasks(final ResourcePackStorage storage, final Consumer<Supplier<Content>> submitter) {
        submitter.accept(() -> this.convert(storage));
    }

    private Content convert(final ResourcePackStorage storage) {
        final Content output = new InMemoryContent();
        final JsonObject definitions = new JsonObject();
        final List<ResourcePack> builtin = BedrockProtocol.MAPPINGS.getBedrockVanillaResourcePacks();
        final List<ResourcePack> serverPacks = storage.getPackStackTopToBottom().stream()
            .filter(pack -> builtin == null || !builtin.contains(pack))
            .toList();
        for (SoundDefinitions.SoundDefinition definition : storage.getSounds().soundDefinitions().values()) {
            final JsonArray sounds = new JsonArray();
            for (SoundDefinitions.SoundFile file : definition.files()) {
                final String normalizedPath = normalizeAudioPath(file.path());
                if (normalizedPath.isEmpty()) {
                    continue;
                }
                final String path = normalizedPath.endsWith(".ogg") ? normalizedPath : normalizedPath + ".ogg";
                for (ResourcePack pack : serverPacks) {
                    final byte[] audio = pack.content().get(path);
                    if (!isValidOgg(audio)) {
                        continue;
                    }
                    final String audioId = "bedrock/" + id(path);
                    output.put("assets/viabedrock/sounds/" + audioId + ".ogg", audio);
                    final JsonObject sound = new JsonObject();
                    sound.addProperty("name", "viabedrock:" + audioId);
                    copyPositiveFloat(file.properties(), sound, "volume");
                    copyPositiveFloat(file.properties(), sound, "pitch");
                    copyPositiveInt(file.properties(), sound, "weight");
                    copyBoolean(file.properties(), sound, "stream");
                    sounds.add(sound);
                    break;
                }
            }
            if (!sounds.isEmpty()) {
                final String eventId = "bedrock/" + id(definition.name());
                final JsonObject entry = new JsonObject();
                entry.add("sounds", sounds);
                definitions.add(eventId, entry);
                storage.getConvertedSounds().put(definition.name(), "viabedrock:" + eventId);
            }
        }
        if (!definitions.isEmpty()) {
            output.putJson("assets/viabedrock/sounds.json", definitions);
        }
        return output;
    }

    private static String normalizeAudioPath(final String raw) {
        if (raw == null) {
            return "";
        }
        String path = raw.replace('\\', '/').trim();
        while (path.startsWith("./")) {
            path = path.substring(2);
        }
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        return path;
    }

    private static boolean isValidOgg(final byte[] audio) {
        return audio != null && audio.length >= 4
            && audio[0] == 'O' && audio[1] == 'g' && audio[2] == 'g' && audio[3] == 'S';
    }

    private static void copyPositiveFloat(final JsonObject source, final JsonObject target, final String key) {
        final JsonElement element = source.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isNumber()) {
            final float value = primitive.getAsFloat();
            if (Float.isFinite(value) && value > 0F) {
                target.addProperty(key, value);
            }
        }
    }

    private static void copyPositiveInt(final JsonObject source, final JsonObject target, final String key) {
        final JsonElement element = source.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isNumber()) {
            final int value = primitive.getAsInt();
            if (value > 0) {
                target.addProperty(key, value);
            }
        }
    }

    private static void copyBoolean(final JsonObject source, final JsonObject target, final String key) {
        final JsonElement element = source.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isBoolean()) {
            target.addProperty(key, primitive.getAsBoolean());
        }
    }

    private static UUID id(final String value) {
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }

}
