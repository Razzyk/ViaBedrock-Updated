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
package net.raphimc.viabedrock.protocol.types.recipe;

import com.viaversion.viaversion.api.type.Type;
import io.netty.buffer.ByteBuf;

import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

public class NetworkItemDescriptorType extends Type<ItemDescriptor> {

    public NetworkItemDescriptorType() {
        super(ItemDescriptor.class);
    }

    @Override
    public ItemDescriptor read(final ByteBuf buffer) {
        final int variant = BedrockTypes.UNSIGNED_VAR_INT.read(buffer);
        final ItemDescriptor descriptor;
        if (variant == 0) {
            BedrockTypes.VAR_INT.read(buffer); // unused aux value
            descriptor = new ItemDescriptor.InvalidDescriptor();
        } else if (variant == 1) {
            final String type = BedrockTypes.STRING.read(buffer);
            final String value = BedrockTypes.STRING.read(buffer);
            final int aux = BedrockTypes.VAR_INT.read(buffer);
            descriptor = switch (type) {
                case "name" -> new ItemDescriptor.DeferredDescriptor(value, aux);
                case "item_tag" -> new ItemDescriptor.ItemTagDescriptor(value);
                case "tags" -> new ItemDescriptor.MolangDescriptor(value, 0);
                default -> new ItemDescriptor.InvalidDescriptor();
            };
        } else {
            throw new IllegalArgumentException("Unknown recipe ingredient variant: " + variant);
        }
        return descriptor.withAmount(BedrockTypes.VAR_INT.read(buffer));
    }

    @Override
    public void write(final ByteBuf buffer, final ItemDescriptor value) {
        if (value instanceof ItemDescriptor.InvalidDescriptor) {
            BedrockTypes.UNSIGNED_VAR_INT.write(buffer, 0);
            BedrockTypes.VAR_INT.write(buffer, (int) Short.MAX_VALUE);
        } else {
            BedrockTypes.UNSIGNED_VAR_INT.write(buffer, 1);
            if (value instanceof ItemDescriptor.DeferredDescriptor named) {
                BedrockTypes.STRING.write(buffer, "name");
                BedrockTypes.STRING.write(buffer, named.fullName());
                BedrockTypes.VAR_INT.write(buffer, named.auxValue());
            } else if (value instanceof ItemDescriptor.ItemTagDescriptor tagged) {
                BedrockTypes.STRING.write(buffer, "item_tag");
                BedrockTypes.STRING.write(buffer, tagged.itemTag());
                BedrockTypes.VAR_INT.write(buffer, (int) Short.MAX_VALUE);
            } else if (value instanceof ItemDescriptor.MolangDescriptor expression) {
                BedrockTypes.STRING.write(buffer, "tags");
                BedrockTypes.STRING.write(buffer, expression.tagExpression());
                BedrockTypes.VAR_INT.write(buffer, (int) Short.MAX_VALUE);
            } else {
                throw new IllegalArgumentException("Recipe ingredient must refer to an item by name or tag");
            }
        }
        BedrockTypes.VAR_INT.write(buffer, value.amount());
    }

}
