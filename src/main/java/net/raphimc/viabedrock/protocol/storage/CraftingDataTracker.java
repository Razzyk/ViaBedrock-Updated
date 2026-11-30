/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2025 RK_01/RaphiMC and contributors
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

import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.model.recipe.ShapedRecipe;
import net.raphimc.viabedrock.protocol.model.recipe.ShapelessRecipe;
import net.raphimc.viabedrock.protocol.model.recipe.SmithingRecipe;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class CraftingDataTracker extends StoredObject {

    public static final int UNLOCKED_TYPE_EMPTY = 0;
    public static final int UNLOCKED_TYPE_INITIALLY_UNLOCKED = 1;
    public static final int UNLOCKED_TYPE_NEWLY_UNLOCKED = 2;
    public static final int UNLOCKED_TYPE_REMOVE_UNLOCKED = 3;
    public static final int UNLOCKED_TYPE_REMOVE_ALL_UNLOCKED = 4;

    private List<CraftingDataStorage> craftingDataList = new ArrayList<>();
    private final Map<Integer, CraftingDataStorage> recipesByNetworkId = new LinkedHashMap<>();
    private final Map<String, List<CraftingDataStorage>> recipesByUniqueId = new LinkedHashMap<>();
    private final Set<String> unlockedRecipeIds = new LinkedHashSet<>();
    private boolean unlockedRecipesRestricted;

    public CraftingDataTracker(final UserConnection user) {
        super(user);
    }

    public List<CraftingDataStorage> getCraftingDataList() {
        return this.craftingDataList;
    }

    public CraftingDataStorage getRecipeByNetworkId(final int networkId) {
        return this.recipesByNetworkId.get(networkId);
    }

    public void updateCraftingDataList(final List<CraftingDataStorage> recipes, final boolean clear) {
        final Map<Integer, CraftingDataStorage> byId = new LinkedHashMap<>();
        if (!clear) {
            for (CraftingDataStorage recipe : this.craftingDataList) {
                byId.put(recipe.networkId(), recipe);
            }
        }
        for (CraftingDataStorage recipe : recipes) {
            byId.put(recipe.networkId(), recipe);
        }
        this.craftingDataList = List.copyOf(byId.values());
        this.recipesByNetworkId.clear();
        this.recipesByNetworkId.putAll(byId);
        this.recipesByUniqueId.clear();
        for (CraftingDataStorage entry : this.craftingDataList) {
            if (entry.recipe() != null && entry.recipe().getUniqueId() != null) {
                this.recipesByUniqueId.computeIfAbsent(entry.recipe().getUniqueId(), ignored -> new ArrayList<>()).add(entry);
            }
        }
    }

    public void handleUnlockedRecipes(final UserConnection user, final int unlockType, final String[] recipeIds) {
        switch (unlockType) {
            case UNLOCKED_TYPE_EMPTY -> {
                this.unlockedRecipesRestricted = false;
                this.unlockedRecipeIds.clear();
                this.sendJavaRecipeBook(user);
            }
            case UNLOCKED_TYPE_INITIALLY_UNLOCKED -> {
                this.unlockedRecipesRestricted = true;
                this.unlockedRecipeIds.clear();
                for (String recipeId : recipeIds) {
                    this.unlockedRecipeIds.add(recipeId);
                }
                this.sendJavaRecipeBook(user);
            }
            case UNLOCKED_TYPE_NEWLY_UNLOCKED -> {
                this.unlockedRecipesRestricted = true;
                final List<CraftingDataStorage> added = new ArrayList<>();
                for (String recipeId : recipeIds) {
                    if (this.unlockedRecipeIds.add(recipeId)) {
                        final List<CraftingDataStorage> matches = this.recipesByUniqueId.get(recipeId);
                        if (matches != null) {
                            for (CraftingDataStorage entry : matches) {
                                if (entry.recipe() != null && entry.recipe().isRecipeBookDisplayable()) {
                                    added.add(entry);
                                }
                            }
                        }
                    }
                }
                if (!added.isEmpty()) {
                    this.sendJavaRecipeBookEntries(user, added, (byte) 0x03, false);
                }
            }
            case UNLOCKED_TYPE_REMOVE_UNLOCKED -> {
                final List<Integer> removedIds = new ArrayList<>();
                for (String recipeId : recipeIds) {
                    if (this.unlockedRecipeIds.remove(recipeId)) {
                        final List<CraftingDataStorage> matches = this.recipesByUniqueId.get(recipeId);
                        if (matches != null) {
                            for (CraftingDataStorage entry : matches) {
                                removedIds.add(entry.networkId());
                            }
                        }
                    }
                }
                if (!removedIds.isEmpty()) {
                    this.sendJavaRecipeBookRemove(user, removedIds);
                }
            }
            case UNLOCKED_TYPE_REMOVE_ALL_UNLOCKED -> {
                this.unlockedRecipesRestricted = true;
                this.unlockedRecipeIds.clear();
                this.sendJavaRecipeBookEntries(user, List.of(), (byte) 0x00, true);
            }
            default -> ViaBedrock.getPlatform().getLogger().warning("Unknown UnlockedRecipes type: " + unlockType);
        }
    }

    public CraftingDataStorage getRecipeData(final Container container, final String tag) {
        final int gridSize = container.type() == ContainerType.HUD ? 2 : 3;
        for (CraftingDataStorage craftingData : this.getCraftingDataList()) {
            if (craftingData.recipe() == null || !craftingData.recipe().getRecipeTag().equals(tag)) {
                continue;
            }

            switch (craftingData.type()) {
                case SHAPELESS, USER_DATA_SHAPELESS -> {
                    if (this.matchShapelessRecipe(container, (ShapelessRecipe) craftingData.recipe(), gridSize)) {
                        return craftingData;
                    }
                }
                case SHAPED -> {
                    if (this.matchShapedRecipe(container, (ShapedRecipe) craftingData.recipe(), gridSize)) {
                        return craftingData;
                    }
                }
                case SMITHING_TRIM, SMITHING_TRANSFORM -> {
                    final SmithingRecipe smithingRecipe = (SmithingRecipe) craftingData.recipe();
                    if (smithingRecipe.getTemplate().matchesItem(this.user(), container.getItem(53))
                            && smithingRecipe.getBaseIngredient().matchesItem(this.user(), container.getItem(51))
                            && smithingRecipe.getAdditionIngredient().matchesItem(this.user(), container.getItem(52))) {
                        return craftingData;
                    }
                }
                default -> ViaBedrock.getPlatform().getLogger().warning(
                        "Unknown recipe type: " + craftingData.type() + " in recipe " + craftingData.recipe().getUniqueId()
                );
            }
        }
        return null;
    }

    private boolean matchShapelessRecipe(final Container container, final ShapelessRecipe recipe, final int gridSize) {
        final boolean[] used = new boolean[gridSize * gridSize];
        for (ItemDescriptor descriptor : recipe.getIngredients()) {
            if (!this.findMatchingSlot(container, descriptor, used)) {
                return false;
            }
        }
        return this.noExtraItems(container, used);
    }

    private boolean matchShapedRecipe(final Container container, final ShapedRecipe recipe, final int gridSize) {
        final int height = recipe.getPattern().length;
        final int width = recipe.getPattern()[0].length;
        if (height > gridSize || width > gridSize) {
            return false;
        }

        for (int startY = 0; startY <= gridSize - height; startY++) {
            for (int startX = 0; startX <= gridSize - width; startX++) {
                if ((this.checkPattern(container, recipe, startX, startY, gridSize, false)
                    || (width > 1 && this.checkPattern(container, recipe, startX, startY, gridSize, true)))
                    && this.noExtraItemsOutsidePattern(container, startX, startY, width, height, gridSize)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean findMatchingSlot(final Container container, final ItemDescriptor descriptor, final boolean[] used) {
        for (int slot = 0; slot < used.length; slot++) {
            if (used[slot]) {
                continue;
            }
            final int inputSlot = container.bedrockSlot(slot + 1);
            final BedrockItem item = container.getItem(inputSlot);
            if (descriptor.matchesItem(this.user(), item)) {
                used[slot] = true;
                return true;
            }
        }
        return false;
    }

    private boolean noExtraItems(final Container container, final boolean[] used) {
        for (int slot = 0; slot < used.length; slot++) {
            final int inputSlot = container.bedrockSlot(slot + 1);
            if (!used[slot] && !container.getItem(inputSlot).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private boolean checkPattern(final Container container, final ShapedRecipe recipe, final int startX, final int startY, final int gridSize, final boolean mirrored) {
        final int height = recipe.getPattern().length;
        final int width = recipe.getPattern()[0].length;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                final int patternX = mirrored ? (width - 1 - x) : x;
                final ItemDescriptor descriptor = recipe.getPattern()[y][patternX];
                final BedrockItem item = container.getItem(container.bedrockSlot((startY + y) * gridSize + (startX + x) + 1));
                if (!descriptor.matchesItem(this.user(), item)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean noExtraItemsOutsidePattern(final Container container, final int startX, final int startY, final int width, final int height, final int gridSize) {
        for (int gx = 0; gx < gridSize; gx++) {
            for (int gy = 0; gy < gridSize; gy++) {
                if (gx >= startX && gx < startX + width && gy >= startY && gy < startY + height) {
                    continue;
                }
                if (!container.getItem(container.bedrockSlot(gy * gridSize + gx + 1)).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    public void sendJavaUpdateRecipes(final UserConnection user) {
        final ItemRewriter itemRewriter = user.get(ItemRewriter.class);

        final List<StonecuttingDisplay> displays = new ArrayList<>();
        for (CraftingDataStorage entry : this.craftingDataList) {
            if (!(entry.recipe() instanceof ShapelessRecipe recipe) || !recipe.getRecipeTag().equals("stonecutter")
                || recipe.getIngredients().isEmpty() || recipe.getResults().isEmpty()) {
                continue;
            }
            final ItemDescriptor ingredient = recipe.getIngredients().get(0);
            final int[] javaIds = ingredient.resolveJavaItemIds(user);
            if (javaIds.length > 0) {
                displays.add(new StonecuttingDisplay(javaIds[0], itemRewriter.javaItem(recipe.getResults().get(0))));
            }
        }
        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_3.UPDATE_RECIPES, user);
        packet.write(Types.VAR_INT, 0); // property sets
        packet.write(Types.VAR_INT, displays.size());
        for (StonecuttingDisplay display : displays) {
            packet.write(Types.VAR_INT, 2); // one item in the holder set
            packet.write(Types.VAR_INT, display.ingredient());
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item_stack")); // Type
            packet.write(VersionedTypes.V26_3.itemTemplate, display.result());
        }

        packet.send(BedrockProtocol.class);
    }

    public void sendJavaRecipeBook(final UserConnection user) {
        if (this.craftingDataList.isEmpty()) {
            return;
        }
        final List<CraftingDataStorage> entries = new ArrayList<>();
        final Set<Integer> seenIds = new HashSet<>();
        for (CraftingDataStorage entry : this.craftingDataList) {
            if (entry.recipe() == null || !entry.recipe().isRecipeBookDisplayable()) {
                continue;
            }
            if (this.unlockedRecipesRestricted && !this.unlockedRecipeIds.contains(entry.recipe().getUniqueId())) {
                continue;
            }
            if (seenIds.add(entry.networkId())) {
                entries.add(entry);
            }
        }
        this.sendJavaRecipeBookEntries(user, entries, (byte) 0x00, true);
    }

    private void sendJavaRecipeBookEntries(final UserConnection user, final List<CraftingDataStorage> entries, final byte flags, final boolean replace) {
        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_3.RECIPE_BOOK_ADD, user);
        packet.write(Types.VAR_INT, entries.size());
        for (CraftingDataStorage craftingData : entries) {
            packet.write(Types.VAR_INT, craftingData.networkId()); // RecipeDisplayId
            craftingData.recipe().writeJavaRecipeData(packet, user); // RecipeDisplay
            packet.write(Types.OPTIONAL_VAR_INT, null); // OptionalInt group
            packet.write(Types.VAR_INT, craftingData.recipe().getJavaRecipeBookCategory()); // RecipeBookCategory
            this.writeCraftingRequirements(packet, user, craftingData.recipe().getRecipeIngredients());
            packet.write(Types.BYTE, flags); // flags (0x01 notification, 0x02 highlight)
        }
        packet.write(Types.BOOLEAN, replace);
        packet.send(BedrockProtocol.class);
    }

    private void sendJavaRecipeBookRemove(final UserConnection user, final List<Integer> recipeIds) {
        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_3.RECIPE_BOOK_REMOVE, user);
        packet.write(Types.VAR_INT, recipeIds.size());
        for (int recipeId : recipeIds) {
            packet.write(Types.VAR_INT, recipeId);
        }
        packet.send(BedrockProtocol.class);
    }

    private void writeCraftingRequirements(final PacketWrapper packet, final UserConnection user, final List<ItemDescriptor> ingredients) {
        if (ingredients.isEmpty()) {
            packet.write(Types.BOOLEAN, false);
            return;
        }
        final List<int[]> resolved = new ArrayList<>(ingredients.size());
        for (ItemDescriptor ingredient : ingredients) {
            final int[] ids = ingredient.resolveJavaItemIds(user);
            if (ids.length == 0) {
                packet.write(Types.BOOLEAN, false);
                return;
            }
            resolved.add(ids);
        }
        packet.write(Types.BOOLEAN, true);
        packet.write(Types.VAR_INT, resolved.size());
        for (int[] ids : resolved) {
            packet.write(Types.VAR_INT, ids.length + 1); // direct HolderSet<Item>
            for (int id : ids) {
                packet.write(Types.VAR_INT, id);
            }
        }
    }

    public boolean isUnlocked(final String uniqueId) {
        return !this.unlockedRecipesRestricted || this.unlockedRecipeIds.contains(uniqueId);
    }

    private record StonecuttingDisplay(int ingredient, Item result) {
    }

}
