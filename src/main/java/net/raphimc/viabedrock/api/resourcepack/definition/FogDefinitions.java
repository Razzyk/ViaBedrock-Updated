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
package net.raphimc.viabedrock.api.resourcepack.definition;

import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.Key;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;

import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;

public class FogDefinitions {

    private final Map<String, FogDefinition> fogs = new HashMap<>();

    public FogDefinitions(final ResourcePackStorage resourcePackStorage) {
        for (ResourcePack pack : resourcePackStorage.getPackStackBottomToTop()) {
            for (String fogPath : pack.content().getFilesDeep("fogs/", ".json")) {
                try {
                    final JsonObject root = pack.content().getJson(fogPath);
                    if (root == null || !root.has("minecraft:fog_settings")) {
                        continue;
                    }
                    final JsonObject fog = root.getAsJsonObject("minecraft:fog_settings");
                    final JsonObject description = fog.getAsJsonObject("description");
                    if (description == null || !description.has("identifier")) {
                        continue;
                    }
                    final String identifier = Key.namespaced(description.get("identifier").getAsString());
                    final Map<String, Integer> colors = new HashMap<>();
                    final Map<String, FogDistance> distances = new HashMap<>();
                    final JsonObject distance = fog.getAsJsonObject("distance");
                    if (distance == null) {
                        continue;
                    }
                    for (Map.Entry<String, JsonElement> entry : distance.entrySet()) {
                        if (!entry.getValue().isJsonObject()) {
                            continue;
                        }
                        final JsonObject value = entry.getValue().getAsJsonObject();
                        Integer color = null;
                        if (value.has("fog_color") && value.get("fog_color").isJsonPrimitive()) {
                            color = parseRgbHex(value.get("fog_color").getAsString());
                            if (color != null) {
                                colors.put(entry.getKey(), color);
                            }
                        }
                        final float start = value.has("fog_start") ? value.get("fog_start").getAsFloat() : Float.NaN;
                        final float end = value.has("fog_end") ? value.get("fog_end").getAsFloat() : Float.NaN;
                        final boolean relative = value.has("render_distance_type") && value.get("render_distance_type").getAsString().equals("render");
                        distances.put(entry.getKey(), new FogDistance(color, start, end, relative));
                    }
                    this.fogs.put(identifier, new FogDefinition(identifier, Map.copyOf(colors), Map.copyOf(distances)));
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to parse fog definition " + fogPath + " in pack " + pack.key(), e);
                }
            }
        }
    }

    public FogDefinition get(final String identifier) {
        return this.fogs.get(identifier);
    }

    private static Integer parseRgbHex(final String raw) {
        if (raw == null) {
            return null;
        }
        final String hex = raw.startsWith("#") ? raw.substring(1) : raw;
        if (hex.length() < 6) {
            return null;
        }
        return (int) (Long.parseLong(hex.length() > 6 ? hex.substring(hex.length() - 6) : hex, 16) & 0xFFFFFFL);
    }

    public record FogDefinition(String identifier, Map<String, Integer> colors, Map<String, FogDistance> distances) {
    }

    public record FogDistance(Integer color, float start, float end, boolean relative) {
    }

}
