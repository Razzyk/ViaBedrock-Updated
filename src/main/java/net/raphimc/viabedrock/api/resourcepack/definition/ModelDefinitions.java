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

import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonElement;
import com.viaversion.viaversion.libs.gson.JsonObject;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import org.cube.converter.model.impl.bedrock.BedrockGeometryModel;
import org.cube.converter.parser.bedrock.geometry.BedrockGeometryParser;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

public class ModelDefinitions {

    private final Map<String, BedrockGeometryModel> entityModels = new HashMap<>();
    private final Set<String> entityTextureMeshes = new HashSet<>();
    private final Map<String, BedrockGeometryModel> blockModels = new HashMap<>();
    private final Set<String> legacyIdentifiers = new HashSet<>();

    public ModelDefinitions(final ResourcePackStorage resourcePackStorage) {
        for (ResourcePack pack : resourcePackStorage.getPackStackBottomToTop()) {
            for (String modelPath : pack.content().getFilesDeep("models/", ".json")) {
                try {
                    final JsonObject document = pack.content().getJson(modelPath);
                    if (document == null) {
                        continue;
                    }
                    final Iterable<BedrockGeometryModel> models = BedrockGeometryParser.parse(document.toString());
                    final Map<String, Boolean> textureMeshes = textureMeshes(document);
                    final boolean modern = document.has("minecraft:geometry");
                    for (BedrockGeometryModel bedrockGeometry : models) {
                        if (modern && this.legacyIdentifiers.contains(bedrockGeometry.getIdentifier())) {
                            continue;
                        }
                        if (!modern) {
                            this.legacyIdentifiers.add(bedrockGeometry.getIdentifier());
                        }
                        if (modelPath.startsWith("models/entity/")) {
                            this.entityModels.put(bedrockGeometry.getIdentifier(), bedrockGeometry);
                            this.entityTextureMeshes.remove(bedrockGeometry.getIdentifier());
                            if (Boolean.TRUE.equals(textureMeshes.get(bedrockGeometry.getIdentifier()))) {
                                this.entityTextureMeshes.add(bedrockGeometry.getIdentifier());
                            }
                        }
                        this.blockModels.put(bedrockGeometry.getIdentifier(), bedrockGeometry);
                    }
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to parse model definition " + modelPath + " in pack " + pack.key(), e);
                }
            }
        }
    }

    public BedrockGeometryModel getEntityModel(final String name) {
        return this.entityModels.get(name);
    }

    public Map<String, BedrockGeometryModel> entityModels() {
        return Collections.unmodifiableMap(this.entityModels);
    }

    public boolean hasEntityTextureMeshes(final String identifier) {
        return this.entityTextureMeshes.contains(identifier);
    }

    public BedrockGeometryModel getBlockModel(final String name) {
        return this.blockModels.get(name);
    }

    public Map<String, BedrockGeometryModel> blockModels() {
        return Collections.unmodifiableMap(this.blockModels);
    }

    private static Map<String, Boolean> textureMeshes(final JsonObject document) {
        final Map<String, Boolean> models = new HashMap<>();
        if (document.get("minecraft:geometry") instanceof JsonArray geometries) {
            for (final JsonElement value : geometries) {
                if (value instanceof JsonObject geometry) {
                    recordTextureMeshes(models, geometry, "minecraft:geometry");
                }
            }
        }
        for (final Map.Entry<String, JsonElement> entry : document.entrySet()) {
            if (entry.getKey().startsWith("geometry.") && entry.getValue() instanceof JsonObject geometry) {
                recordTextureMeshes(models, geometry, entry.getKey());
            }
        }
        return models;
    }

    private static void recordTextureMeshes(final Map<String, Boolean> models, final JsonObject geometry, final String fallbackIdentifier) {
        final JsonObject description = geometry.has("description") && geometry.get("description").isJsonObject()
            ? geometry.getAsJsonObject("description")
            : geometry;
        final String identifier = description.has("identifier") && description.get("identifier").isJsonPrimitive()
            ? description.get("identifier").getAsString()
            : fallbackIdentifier;
        final JsonArray bones = geometry.getAsJsonArray("bones");
        final boolean hasTextureMeshes = bones != null && bones.asList().stream().anyMatch(value ->
            value.isJsonObject() && value.getAsJsonObject().get("texture_meshes") instanceof JsonArray meshes && !meshes.isEmpty());
        models.put(identifier, hasTextureMeshes);
    }

}
