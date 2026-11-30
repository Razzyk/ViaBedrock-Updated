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
package net.raphimc.viabedrock.protocol.model.recipe;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;

import net.raphimc.viabedrock.protocol.model.BedrockItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class ShapedRecipe extends Recipe {

    private final ItemDescriptor[][] pattern;
    private final List<BedrockItem> results;
    private final boolean mirrored;

    public ShapedRecipe(final String uniqueId, final UUID recipeId, final String recipeTag, final int priority, final ItemDescriptor[][] pattern, final List<BedrockItem> results, final boolean mirrored) {
        super(uniqueId, recipeId, recipeTag, priority);
        this.pattern = pattern;
        this.results = results;
        this.mirrored = mirrored;
    }

    public ItemDescriptor[][] getPattern() {
        return this.pattern;
    }

    public List<BedrockItem> getResults() {
        return this.results;
    }

    public boolean isMirrored() {
        return this.mirrored;
    }

    @Override
    public boolean isRecipeBookDisplayable() {
        return "crafting_table".equals(this.getRecipeTag()) && this.pattern.length > 0 && this.pattern[0].length > 0 && !this.results.isEmpty();
    }

    @Override
    public List<ItemDescriptor> getRecipeIngredients() {
        final List<ItemDescriptor> required = new ArrayList<>();
        for (ItemDescriptor[] row : this.pattern) {
            for (ItemDescriptor descriptor : row) {
                if (descriptor.getType() != ItemDescriptorType.INVALID) {
                    required.add(descriptor);
                }
            }
        }
        return required;
    }

    @Override
    public void writeJavaRecipeData(final PacketWrapper packet, final UserConnection user) {
        packet.write(Types.VAR_INT, 1); // crafting_shaped
        packet.write(Types.VAR_INT, this.pattern[0].length); // width
        packet.write(Types.VAR_INT, this.pattern.length); // height
        packet.write(Types.VAR_INT, this.pattern[0].length * this.pattern.length); // ingredients count
        for (ItemDescriptor[] row : this.pattern) {
            for (ItemDescriptor descriptor : row) {
                descriptor.writeJavaIngredientData(packet, user);
            }
        }
        ItemDescriptor.writeJavaItemSlotDisplay(packet, user, this.results.get(0));
        ItemDescriptor.writeJavaNamedItemSlotDisplay(packet, "minecraft:crafting_table");
    }

    @Override
    public String toString() {
        return "ShapedRecipe{"
                + "pattern=" + Arrays.deepToString(this.pattern)
                + ", results=" + this.results
                + ", mirrored=" + this.mirrored
                + "} " + super.toString();
    }

}
