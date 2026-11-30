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

import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.libs.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

final class ConverterDataManifest {

    static final String SUFFIX = ".converter.json";
    private static final int VERSION = 2;
    private static final Pattern SHA1 = Pattern.compile("[0-9a-f]{40}");

    private ConverterDataManifest() {
    }

    static byte[] encodeIndex(final String sha1, final Map<String, Object> converterData, final Map<String, String> convertedSounds) {
        if (!SHA1.matcher(sha1).matches()) {
            throw new IllegalArgumentException("Invalid converted pack digest");
        }
        final JsonObject manifest = encode(converterData, convertedSounds);
        manifest.addProperty("sha1", sha1);
        return manifest.toString().getBytes(StandardCharsets.UTF_8);
    }

    static Index decodeIndex(final String source) {
        final JsonObject manifest = JsonParser.parseString(source).getAsJsonObject();
        final String sha1 = manifest.get("sha1").getAsString();
        if (!SHA1.matcher(sha1).matches()) {
            throw new IllegalArgumentException("Invalid converted pack digest");
        }
        if (!manifest.has("version") || manifest.get("version").getAsInt() != VERSION) {
            throw new IllegalArgumentException("Unsupported converter metadata version");
        }
        final Map<String, Object> converterData = decodeConverterData(manifest);
        final Map<String, String> convertedSounds = decodeConvertedSounds(manifest);
        return new Index(sha1, converterData, convertedSounds);
    }

    private static JsonObject encode(final Map<String, Object> converterData, final Map<String, String> convertedSounds) {
        final JsonObject manifest = new JsonObject();
        manifest.addProperty("version", VERSION);
        final JsonObject scales = new JsonObject();
        final JsonObject attachables = new JsonObject();
        final JsonObject missing = new JsonObject();
        converterData.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            if (entry.getKey().startsWith("ce_") && entry.getKey().endsWith("_scale") && entry.getValue() instanceof Number scale && Float.isFinite(scale.floatValue())) {
                scales.addProperty(entry.getKey(), scale.doubleValue());
            } else if (entry.getKey().startsWith("ca_") && entry.getValue() instanceof Boolean ready) {
                attachables.addProperty(entry.getKey(), ready);
            } else if (entry.getKey().startsWith("model_missing_") && entry.getValue() instanceof String reason) {
                missing.addProperty(entry.getKey(), reason);
            } else {
                throw new IllegalArgumentException("Unsupported converter metadata " + entry.getKey());
            }
        });
        manifest.add("entity_scales", scales);
        manifest.add("attachable_models", attachables);
        manifest.add("unresolved_models", missing);

        final JsonObject sounds = new JsonObject();
        convertedSounds.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> sounds.addProperty(entry.getKey(), entry.getValue()));
        manifest.add("converted_sounds", sounds);
        return manifest;
    }

    private static Map<String, Object> decodeConverterData(final JsonObject manifest) {
        final Map<String, Object> data = new LinkedHashMap<>();
        if (manifest.has("entity_scales")) {
            for (Map.Entry<String, JsonElement> entry : manifest.getAsJsonObject("entity_scales").entrySet()) {
                final float scale = entry.getValue().getAsFloat();
                if (!entry.getKey().startsWith("ce_") || !entry.getKey().endsWith("_scale") || !Float.isFinite(scale)) {
                    throw new IllegalArgumentException("Invalid converted entity scale");
                }
                data.put(entry.getKey(), scale);
            }
        }
        if (manifest.has("attachable_models")) {
            for (Map.Entry<String, JsonElement> entry : manifest.getAsJsonObject("attachable_models").entrySet()) {
                if (!entry.getKey().startsWith("ca_") || !entry.getValue().getAsJsonPrimitive().isBoolean()) {
                    throw new IllegalArgumentException("Invalid converted attachable readiness");
                }
                data.put(entry.getKey(), entry.getValue().getAsBoolean());
            }
        }
        if (manifest.has("unresolved_models")) {
            for (Map.Entry<String, JsonElement> entry : manifest.getAsJsonObject("unresolved_models").entrySet()) {
                if (!entry.getKey().startsWith("model_missing_") || !entry.getValue().getAsJsonPrimitive().isString()) {
                    throw new IllegalArgumentException("Invalid unresolved model asset");
                }
                data.put(entry.getKey(), entry.getValue().getAsString());
            }
        }
        return Map.copyOf(data);
    }

    private static Map<String, String> decodeConvertedSounds(final JsonObject manifest) {
        final Map<String, String> sounds = new LinkedHashMap<>();
        if (manifest.has("converted_sounds")) {
            for (Map.Entry<String, JsonElement> entry : manifest.getAsJsonObject("converted_sounds").entrySet()) {
                sounds.put(entry.getKey(), entry.getValue().getAsString());
            }
        }
        return Map.copyOf(sounds);
    }

    record Index(String sha1, Map<String, Object> converterData, Map<String, String> convertedSounds) {
    }

}
