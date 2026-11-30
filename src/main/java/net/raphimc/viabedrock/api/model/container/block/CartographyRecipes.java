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
package net.raphimc.viabedrock.api.model.container.block;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.NumberTag;

import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.model.recipe.ShapelessRecipe;
import net.raphimc.viabedrock.protocol.storage.CraftingDataStorage;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;

final class CartographyRecipes {

    private static final UUID CLONE_UUID = UUID.fromString("442d85ed-8272-4543-a6f1-418f90ded05d");
    private static final UUID EXTEND_UUID = UUID.fromString("8b36268c-1829-483c-a0f1-993b7156a8f2");
    private static final UUID LOCK_UUID = UUID.fromString("602234e4-cac1-4353-8bb7-b1ebff70024b");
    private static final UUID LOCATOR_UUID = UUID.fromString("98c84b38-1085-46bd-b1ce-dd38c159e6cc");

    private CartographyRecipes() {
    }

    static Selection select(final List<CraftingDataStorage> recipes, final Function<UUID, Integer> multiLookup,
                            final BedrockItem input, final String inputName,
                            final BedrockItem additional, final String additionalName,
                            final String name, final BiPredicate<ItemDescriptor, BedrockItem> matches) {
        if (input.isEmpty()) {
            if (additional.isEmpty()) {
                return null;
            }
            final Selection swapped = select(recipes, multiLookup, additional, additionalName, input, inputName, name, matches);
            return swapped == null ? null : new Selection(swapped.operation(), swapped.networkId(),
                    swapped.result(), swapped.additionalCount(), swapped.inputCount());
        }
        if ("minecraft:paper".equals(inputName)) {
            final boolean locator = "minecraft:compass".equals(additionalName);
            if (!additional.isEmpty() && !locator) {
                return null;
            }
            final String id = locator ? "minecraft:cartography_table_locator_map" : "minecraft:cartography_table_map";
            for (CraftingDataStorage entry : recipes) {
                if (entry.recipe() instanceof ShapelessRecipe recipe && recipe.getUniqueId().equals(id)
                        && "cartography_table".equals(recipe.getRecipeTag()) && recipe.getResults().size() == 1) {
                    int inputCount = 0;
                    int additionalCount = 0;
                    boolean valid = true;
                    for (ItemDescriptor ingredient : recipe.getIngredients()) {
                        if (matches.test(ingredient, input)) {
                            inputCount += ingredient.amount();
                        } else if (!additional.isEmpty() && matches.test(ingredient, additional)) {
                            additionalCount += ingredient.amount();
                        } else {
                            valid = false;
                        }
                    }
                    if (valid && inputCount > 0 && input.amount() >= inputCount
                            && additional.amount() >= additionalCount && locator == (additionalCount > 0)) {
                        return new Selection(locator ? Operation.CREATE_LOCATOR : Operation.CREATE,
                                entry.networkId(), named(recipe.getResults().get(0).copy(), name), inputCount, additionalCount);
                    }
                }
            }
            return null;
        }
        final boolean filled = "minecraft:filled_map".equals(inputName);
        if (!filled && !"minecraft:empty_map".equals(inputName)) {
            return null;
        }
        final Operation operation;
        if (additional.isEmpty()) {
            final BedrockItem result = input.copy();
            result.setAmount(1);
            return new Selection(Operation.RENAME, 0, named(result, name), 1, 0);
        } else if ("minecraft:empty_map".equals(additionalName) && filled) {
            operation = Operation.CLONE;
        } else if ("minecraft:paper".equals(additionalName) && filled && input.data() != 6 && mapId(input) != null) {
            operation = Operation.EXTEND;
        } else if ("minecraft:glass_pane".equals(additionalName) && filled && input.data() != 6 && mapId(input) != null) {
            operation = Operation.LOCK;
        } else if ("minecraft:compass".equals(additionalName) && !hasLocator(input, filled)) {
            operation = Operation.LOCATOR;
        } else {
            return null;
        }
        final UUID recipeId = switch (operation) {
            case CLONE -> CLONE_UUID;
            case EXTEND -> EXTEND_UUID;
            case LOCK -> LOCK_UUID;
            case LOCATOR -> LOCATOR_UUID;
            default -> throw new IllegalStateException("Unexpected cartography operation: " + operation);
        };
        final Integer networkId = multiLookup.apply(recipeId);
        if (networkId == null) {
            return null;
        }
        final BedrockItem result = input.copy();
        result.setAmount(operation == Operation.CLONE ? 2 : 1);
        if (operation == Operation.LOCATOR) {
            if (filled) {
                final CompoundTag tag = result.tag() == null ? new CompoundTag() : result.tag();
                tag.putByte("map_display_players", (byte) 1);
                result.setTag(tag);
            } else {
                result.setData(2);
            }
        } else if (operation == Operation.LOCK) {
            result.setData(6);
        }
        return new Selection(operation, networkId, named(result, name), 1, 1);
    }

    static Long mapId(final BedrockItem item) {
        return item.tag() != null && item.tag().get("map_uuid") instanceof NumberTag number ? number.asLong() : null;
    }

    private static boolean hasLocator(final BedrockItem map, final boolean filled) {
        return filled
                ? map.tag() != null && map.tag().get("map_display_players") instanceof NumberTag flag && flag.asByte() != 0
                : map.data() == 2;
    }

    private static BedrockItem named(final BedrockItem item, final String name) {
        final CompoundTag tag = item.tag() == null ? new CompoundTag() : item.tag();
        CompoundTag display = tag.getCompoundTag("display");
        if (!name.isEmpty()) {
            if (display == null) {
                display = new CompoundTag();
                tag.put("display", display);
            }
            display.putString("Name", name);
        } else if (display != null) {
            display.remove("Name");
            if (display.isEmpty()) {
                tag.remove("display");
            }
        }
        item.setTag(tag.isEmpty() ? null : tag);
        item.setNetId(null);
        return item;
    }

    enum Operation {
        CREATE, CREATE_LOCATOR, RENAME, CLONE, EXTEND, LOCK, LOCATOR
    }

    record Selection(Operation operation, int networkId, BedrockItem result, int inputCount, int additionalCount) {
    }

}
