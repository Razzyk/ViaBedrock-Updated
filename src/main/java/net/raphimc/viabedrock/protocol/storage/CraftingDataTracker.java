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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CraftingDataTracker extends StoredObject {

    private List<CraftingDataStorage> craftingDataList = new ArrayList<>();

    public CraftingDataTracker(final UserConnection user) {
        super(user);
    }

    public List<CraftingDataStorage> getCraftingDataList() {
        return this.craftingDataList;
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
    }

    public CraftingDataStorage getRecipeData(final Container container, final String tag) {
        final int gridSize = container.type() == ContainerType.HUD ? 2 : 3;
        for (CraftingDataStorage craftingData : this.getCraftingDataList()) {
            if (craftingData.recipe() == null || !craftingData.recipe().getRecipeTag().equals(tag)) {
                continue;
            }

            switch (craftingData.type()) {
                case SHAPELESS -> {
                    if (this.matchShapelessRecipe(container, (ShapelessRecipe) craftingData.recipe(), gridSize)) {
                        return craftingData;
                    }
                }
                case SHAPED -> {
                    if (this.matchShapedRecipe(container, (ShapedRecipe) craftingData.recipe(), gridSize)) {
                        return craftingData;
                    }
                }
                case USER_DATA_SHAPELESS -> {
                    // TODO: Not supported yet
                }
                case SMITHING_TRIM, SMITHING_TRANSFORM -> {
                    // TODO: Hard coded slots for Smithing Container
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

        for (int startY = 0; startY <= gridSize - height; startY++) {
            for (int startX = 0; startX <= gridSize - width; startX++) {
                if (this.checkPattern(container, recipe, startX, startY, gridSize) && this.noExtraItemsOutsidePattern(container, startX, startY, width, height, gridSize)) {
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

    private boolean checkPattern(final Container container, final ShapedRecipe recipe, final int startX, final int startY, final int gridSize) {
        final int height = recipe.getPattern().length;
        final int width = recipe.getPattern()[0].length;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                final ItemDescriptor descriptor = recipe.getPattern()[y][x];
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
            final Integer bedrockId = ingredient instanceof ItemDescriptor.DeferredDescriptor named ? named.resolveItemId(user)
                : ingredient instanceof ItemDescriptor.DefaultDescriptor numeric ? numeric.itemId() : null;
            if (bedrockId != null) {
                final int javaId = itemRewriter.javaItem(new BedrockItem(bedrockId)).identifier();
                displays.add(new StonecuttingDisplay(javaId, itemRewriter.javaItem(recipe.getResults().get(0))));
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
            ViaBedrock.getPlatform().getLogger().warning("No crafting data available to send Java recipe book.");
            return;
        }

        final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_3.RECIPE_BOOK_ADD, user);
        packet.write(Types.VAR_INT, this.craftingDataList.size()); // Number of recipes
        for (CraftingDataStorage craftingData : this.craftingDataList) {
            packet.write(Types.VAR_INT, craftingData.networkId()); // Recipe ID
            craftingData.recipe().writeJavaRecipeData(packet, user);
            packet.write(Types.OPTIONAL_VAR_INT, craftingData.networkId()); //TODO: Group Id
            packet.write(Types.VAR_INT, 1); // TODO: Category ID
            packet.write(Types.BOOLEAN, false); // Optional Ingredients list
            packet.write(Types.BYTE, (byte) 0x00); // Recipe Flags (0x01: show notification; 0x02: highlight as new)
        }
        packet.write(Types.BOOLEAN, false); //  Replace or Add
        packet.send(BedrockProtocol.class);
    }

    private record StonecuttingDisplay(int ingredient, Item result) {
    }

}
