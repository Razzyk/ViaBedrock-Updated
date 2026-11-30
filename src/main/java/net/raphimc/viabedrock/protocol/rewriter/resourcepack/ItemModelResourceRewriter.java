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

import com.viaversion.viaversion.api.minecraft.item.data.CustomModelData1_21_4;
import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.util.GsonUtil;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.api.util.StringUtil;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import org.cube.converter.converter.enums.RotationType;
import org.cube.converter.model.impl.bedrock.BedrockGeometryModel;
import org.cube.converter.model.impl.java.JavaItemModel;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

public abstract class ItemModelResourceRewriter implements ResourcePackRewriter.Rewriter {

    static final int MAX_ATLAS_TEXTURE_SIZE = 1024;

    private final String subFolder;

    public static CustomModelData1_21_4 getCustomModelData(final String key) {
        return new CustomModelData1_21_4(new float[0], new boolean[0], new String[]{key}, new int[0]);
    }

    public static String unresolvedModelAssets(final ResourcePackStorage storage, final String folder, final String identifier, final String model) {
        final Object failure = storage.getConverterData().get("model_missing_" + folder + '/' + identifier + '/' + model);
        return failure instanceof String message ? message : null;
    }

    public static void requireModelAssets(final ResourcePackStorage storage, final String folder, final String identifier, final String model) {
        final String failure = unresolvedModelAssets(storage, folder, identifier, model);
        if (failure != null) {
            throw new IllegalStateException("Unresolved model " + identifier + '/' + model + ": " + failure);
        }
    }

    public ItemModelResourceRewriter(final String subFolder) {
        this.subFolder = subFolder;
    }

    protected String getJavaTexturePath(final String bedrockPath) {
        final String stripped = bedrockPath.replace('\\', '/').replace("textures/", "");
        return "item/" + this.subFolder + '/' + sanitizePathSegment(stripped);
    }

    protected static String sanitizePathSegment(final String raw) {
        String safe = StringUtil.makeIdentifierValueSafe(raw == null ? "" : raw.replace('\\', '/'));
        while (safe.contains("//")) {
            safe = safe.replace("//", "/");
        }
        while (safe.startsWith("/")) {
            safe = safe.substring(1);
        }
        while (safe.endsWith("/")) {
            safe = safe.substring(0, safe.length() - 1);
        }
        return safe.isEmpty() ? "unknown" : safe;
    }

    protected void recordMissingAssets(final ResourcePackStorage storage, final String identifier, final String model, final String geometry, final String texture,
                                       final boolean hasGeometry, final boolean hasTexture) {
        final String key = "model_missing_" + this.subFolder + '/' + identifier + '/' + model;
        if (hasGeometry && hasTexture) {
            storage.getConverterData().remove(key);
            return;
        }
        final String reason = (!hasGeometry ? "missing geometry " + geometry : "")
            + (!hasGeometry && !hasTexture ? "; " : "")
            + (!hasTexture ? "missing texture " + texture : "");
        storage.getConverterData().put(key, reason);
    }

    static BufferedImage fitAtlas(final BufferedImage source) {
        final int maxSide = Math.max(source.getWidth(), source.getHeight());
        final int factor = (maxSide + MAX_ATLAS_TEXTURE_SIZE - 1) / MAX_ATLAS_TEXTURE_SIZE;
        final int width = Math.max(1, source.getWidth() / factor);
        final int height = Math.max(1, source.getHeight() / factor);
        final BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                result.setRGB(x, y, source.getRGB(x * factor, y * factor));
            }
        }
        return result;
    }

    protected Set<String> copyTextures(final ResourcePackStorage storage, final Collection<String> paths, final ItemModelContent content) {
        final Set<String> resolved = new HashSet<>();
        for (final String path : paths) {
            if (path == null || path.isEmpty() || resolved.contains(path)) {
                continue;
            }
            for (ResourcePack pack : storage.getPackStackTopToBottom()) {
                final Content.LazyImage image = pack.content().getShortnameImage(path);
                if (image != null) {
                    final String target = "assets/viabedrock/textures/" + this.getJavaTexturePath(path) + ".png";
                    final BufferedImage source = image.getImage();
                    if (source != null && Math.max(source.getWidth(), source.getHeight()) > MAX_ATLAS_TEXTURE_SIZE) {
                        content.putPngImage(target, fitAtlas(source));
                    } else if (source != null) {
                        content.putPngImage(target, image);
                    }
                    resolved.add(path);
                    break;
                }
            }
        }
        return resolved;
    }

    protected record CompiledGeometry(String path, byte[] data, List<String> textureKeys, float scale, boolean hasElements) {

        protected static CompiledGeometry compile(final BedrockGeometryModel geometry) {
            final JavaItemModel converted = geometry.toJavaItemModel("", RotationType.POST_1_21_11);
            final JsonObject model = converted.compile();
            final JsonObject texturesObj = model.getAsJsonObject("textures");
            final List<String> textureKeys = texturesObj != null ? texturesObj.keySet().stream().sorted().toList() : List.of();
            model.remove("textures");
            final JsonArray elements = model.getAsJsonArray("elements");
            final byte[] data = GsonUtil.getGson().toJson(model).getBytes(StandardCharsets.UTF_8);
            try {
                final String path = "geometry/" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
                return new CompiledGeometry(path, data, textureKeys, converted.getScale(), elements != null && !elements.isEmpty());
            } catch (final NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        protected JsonObject withTexture(final String texture) {
            final JsonObject variant = new JsonObject();
            variant.addProperty("parent", "viabedrock:" + this.path);
            final JsonObject textures = new JsonObject();
            for (final String direction : this.textureKeys) {
                textures.addProperty(direction, texture);
            }
            variant.add("textures", textures);
            return variant;
        }

    }

    protected class ItemModelContent extends InMemoryContent {

        private final Map<String, String> modelDefinitions = new HashMap<>();
        private final String itemPath;

        protected ItemModelContent(final String itemName) {
            this.itemPath = ItemModelResourceRewriter.this.subFolder + '/' + sanitizePathSegment(itemName);
        }

        protected void putGeometry(final CompiledGeometry geometry) {
            this.put("assets/viabedrock/models/" + geometry.path() + ".json", geometry.data());
        }

        protected void putModel(final String name, final JsonObject json) {
            final JsonObject textures = json.getAsJsonObject("textures");
            if (textures != null && !textures.isEmpty() && !textures.has("particle")) {
                textures.addProperty("particle", "#" + textures.keySet().iterator().next());
            }
            final String modelPath = this.itemPath + '/' + sanitizePathSegment(name);
            this.modelDefinitions.put(name, modelPath);
            this.putJson("assets/viabedrock/models/" + modelPath + ".json", json);
        }

        protected JsonObject modelReference(final String name) {
            final String path = this.modelDefinitions.get(name);
            if (path == null) {
                return null;
            }
            final JsonObject model = new JsonObject();
            model.addProperty("type", "minecraft:model");
            model.addProperty("model", "viabedrock:" + path);
            return model;
        }

        protected void generateItemDefinition() {
            this.generateItemDefinition(null);
        }

        protected void generateItemDefinition(final JsonObject inventoryModel) {
            this.generateItemDefinition(inventoryModel, null);
        }

        protected void generateItemDefinition(final JsonObject inventoryModel, final JsonObject heldModel) {
            final JsonObject model = heldModel != null ? heldModel : this.variantSelector();
            final JsonObject itemDefinitionObj = new JsonObject();
            if (inventoryModel == null) {
                if (this.modelDefinitions.isEmpty() && heldModel == null) {
                    return;
                }
                itemDefinitionObj.add("model", model);
            } else {
                final JsonArray contexts = new JsonArray();
                for (final String context : List.of("gui", "ground", "fixed", "on_shelf")) {
                    contexts.add(context);
                }
                final JsonObject inventory = new JsonObject();
                inventory.add("when", contexts);
                inventory.add("model", inventoryModel);
                final JsonArray cases = new JsonArray();
                cases.add(inventory);
                final JsonObject displayModel = new JsonObject();
                displayModel.addProperty("type", "minecraft:select");
                displayModel.addProperty("property", "minecraft:display_context");
                displayModel.add("cases", cases);
                displayModel.add("fallback", model);
                itemDefinitionObj.add("model", displayModel);
            }
            this.putJson("assets/viabedrock/items/" + this.itemPath + ".json", itemDefinitionObj);
        }

        private JsonObject variantSelector() {
            final JsonArray modelCases = new JsonArray();
            for (final String name : this.modelDefinitions.keySet()) {
                final JsonObject caseObj = new JsonObject();
                caseObj.addProperty("when", name);
                caseObj.add("model", this.modelReference(name));
                modelCases.add(caseObj);
            }

            final JsonObject model = new JsonObject();
            if (modelCases.isEmpty()) {
                model.addProperty("type", "minecraft:empty");
            } else {
                model.addProperty("type", "minecraft:select");
                model.addProperty("property", "minecraft:custom_model_data");
                model.add("cases", modelCases);
            }
            return model;
        }

    }

}
