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
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.util.Key;

import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public interface ItemDescriptor {

    ItemDescriptorType getType();

    boolean matchesItem(final UserConnection user, BedrockItem item);

    default int amount() {
        return 1;
    }

    ItemDescriptor withAmount(int amount);

    static boolean matchesAuxValue(final int auxValue, final BedrockItem item) {
        return auxValue == -1 || auxValue == Short.MAX_VALUE || auxValue == item.data() || auxValue == item.auxValue();
    }

    static void writeJavaItemSlotDisplay(final PacketWrapper packet, final UserConnection user, final BedrockItem item) {
        if (item == null || item.isEmpty()) {
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
            return;
        }
        final Item javaItem = user.get(ItemRewriter.class).javaItem(item);
        if (javaItem == null || javaItem.isEmpty()) {
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
            return;
        }
        packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item_stack"));
        packet.write(VersionedTypes.V26_3.itemTemplate, javaItem);
    }

    static void writeJavaNamedItemSlotDisplay(final PacketWrapper packet, final String javaIdentifier) {
        final Integer itemId = BedrockProtocol.MAPPINGS.getJavaItems().get(javaIdentifier);
        if (itemId == null) {
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
            return;
        }
        packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item"));
        packet.write(Types.VAR_INT, itemId);
    }

    default int[] resolveJavaItemIds(final UserConnection user) {
        return new int[0];
    }

    default void writeJavaIngredientData(final PacketWrapper packet, final UserConnection user) {
        packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
    }

    record ComplexAliasDescriptor(String name, int amount) implements ItemDescriptor {

        public ComplexAliasDescriptor(final String name) {
            this(name, 1);
        }

        @Override
        public ItemDescriptorType getType() {
            return ItemDescriptorType.COMPLEX_ALIAS;
        }

        @Override
        public boolean matchesItem(final UserConnection user, final BedrockItem item) {
            final Integer itemId = this.resolveItemId(user);
            return itemId != null && !item.isEmpty() && item.identifier() == itemId && item.amount() >= this.amount;
        }

        @Override
        public int[] resolveJavaItemIds(final UserConnection user) {
            final Integer itemId = this.resolveItemId(user);
            if (itemId == null) {
                return new int[0];
            }
            final Item javaItem = user.get(ItemRewriter.class).javaItem(new BedrockItem(itemId));
            return javaItem == null || javaItem.isEmpty() ? new int[0] : new int[] {javaItem.identifier()};
        }

        @Override
        public void writeJavaIngredientData(final PacketWrapper packet, final UserConnection user) {
            final int[] ids = this.resolveJavaItemIds(user);
            if (ids.length == 0) {
                packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
                return;
            }
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item"));
            packet.write(Types.VAR_INT, ids[0]);
        }

        private Integer resolveItemId(final UserConnection user) {
            if (this.name == null || this.name.isEmpty()) {
                return null;
            }
            return user.get(ItemRewriter.class).getItems().get(Key.namespaced(this.name));
        }

        @Override
        public ItemDescriptor withAmount(final int amount) {
            return new ComplexAliasDescriptor(this.name, amount);
        }

    }

    record DefaultDescriptor(int itemId, int auxValue, int amount) implements ItemDescriptor {

        public DefaultDescriptor(final int itemId, final int auxValue) {
            this(itemId, auxValue, 1);
        }

        @Override
        public ItemDescriptorType getType() {
            return ItemDescriptorType.DEFAULT;
        }

        @Override
        public boolean matchesItem(final UserConnection user, final BedrockItem item) {
            return ((this.itemId == -1 || this.itemId == 0) && item.isEmpty())
                    || (!item.isEmpty() && item.identifier() == this.itemId && item.amount() >= this.amount && ItemDescriptor.matchesAuxValue(this.auxValue, item));
        }

        @Override
        public int[] resolveJavaItemIds(final UserConnection user) {
            if (this.itemId <= 0) {
                return new int[0];
            }
            final short aux = this.auxValue < 0 || this.auxValue == Short.MAX_VALUE ? 0 : (short) this.auxValue;
            final Item javaItem = user.get(ItemRewriter.class).javaItem(new BedrockItem(this.itemId, aux, (byte) 1));
            return javaItem == null || javaItem.isEmpty() ? new int[0] : new int[] {javaItem.identifier()};
        }

        @Override
        public void writeJavaIngredientData(final PacketWrapper packet, final UserConnection user) {
            final int[] ids = this.resolveJavaItemIds(user);
            if (ids.length == 0) {
                packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
                return;
            }

            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item")); // Slot Display Type
            packet.write(Types.VAR_INT, ids[0]); // Item ID
        }

        @Override
        public ItemDescriptor withAmount(final int amount) {
            return new DefaultDescriptor(this.itemId, this.auxValue, amount);
        }

    }

    record DeferredDescriptor(String fullName, int auxValue, int amount) implements ItemDescriptor {

        public DeferredDescriptor(final String fullName, final int auxValue) {
            this(fullName, auxValue, 1);
        }

        @Override
        public ItemDescriptorType getType() {
            return ItemDescriptorType.DEFERRED;
        }

        @Override
        public boolean matchesItem(final UserConnection user, final BedrockItem item) {
            final Integer itemId = this.resolveItemId(user);
            return itemId != null && !item.isEmpty() && item.identifier() == itemId
                && item.amount() >= this.amount && ItemDescriptor.matchesAuxValue(this.auxValue, item);
        }

        @Override
        public int[] resolveJavaItemIds(final UserConnection user) {
            final Integer itemId = this.resolveItemId(user);
            if (itemId == null) {
                return new int[0];
            }
            final short aux = this.auxValue < 0 || this.auxValue == Short.MAX_VALUE ? 0 : (short) this.auxValue;
            final Item javaItem = user.get(ItemRewriter.class).javaItem(new BedrockItem(itemId, aux, (byte) 1));
            return javaItem == null || javaItem.isEmpty() ? new int[0] : new int[] {javaItem.identifier()};
        }

        @Override
        public void writeJavaIngredientData(final PacketWrapper packet, final UserConnection user) {
            final int[] ids = this.resolveJavaItemIds(user);
            if (ids.length == 0) {
                packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
                return;
            }

            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item")); // Slot Display Type
            packet.write(Types.VAR_INT, ids[0]); // Item ID
        }

        public Integer resolveItemId(final UserConnection user) {
            String identifier = this.fullName;
            final int separator = identifier.lastIndexOf(':');
            if (separator > identifier.indexOf(':') && identifier.substring(separator + 1).matches("[0-9]+")) {
                identifier = identifier.substring(0, separator);
            }
            return user.get(ItemRewriter.class).getItems().get(Key.namespaced(identifier));
        }

        @Override
        public ItemDescriptor withAmount(final int amount) {
            return new DeferredDescriptor(this.fullName, this.auxValue, amount);
        }

    }

    record InvalidDescriptor() implements ItemDescriptor {

        @Override
        public ItemDescriptorType getType() {
            return ItemDescriptorType.INVALID;
        }

        @Override
        public boolean matchesItem(final UserConnection user, final BedrockItem item) {
            return item.isEmpty();
        }

        @Override
        public void writeJavaIngredientData(final PacketWrapper packet, final UserConnection user) {
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty")); // Slot Display Type
        }

        @Override
        public ItemDescriptor withAmount(final int amount) {
            return this;
        }

    }

    record ItemTagDescriptor(String itemTag, int amount) implements ItemDescriptor {

        public ItemTagDescriptor(final String itemTag) {
            this(itemTag, 1);
        }

        @Override
        public ItemDescriptorType getType() {
            return ItemDescriptorType.ITEM_TAG;
        }

        @Override
        public boolean matchesItem(final UserConnection user, final BedrockItem item) {
            if (item.isEmpty() || item.amount() < this.amount) {
                return false;
            }
            final ItemRewriter itemRewriter = user.get(ItemRewriter.class);
            final String itemName = itemRewriter.getItems().inverse().get(item.identifier());
            final Set<String> tags = BedrockProtocol.MAPPINGS.getBedrockItemTags().get(itemName);

            if (tags == null || tags.isEmpty()) {
                return false;
            }

            return tags.contains(this.itemTag);
        }

        @Override
        public int[] resolveJavaItemIds(final UserConnection user) {
            final ItemRewriter itemRewriter = user.get(ItemRewriter.class);
            final Set<Integer> resolved = new LinkedHashSet<>();
            for (Map.Entry<String, Set<String>> entry : BedrockProtocol.MAPPINGS.getBedrockItemTags().entrySet()) {
                if (!entry.getValue().contains(this.itemTag)) {
                    continue;
                }
                final Integer bedrockId = itemRewriter.getItems().get(entry.getKey());
                if (bedrockId == null) {
                    continue;
                }
                final Item javaItem = itemRewriter.javaItem(new BedrockItem(bedrockId));
                if (javaItem != null && !javaItem.isEmpty()) {
                    resolved.add(javaItem.identifier());
                }
            }
            final int[] ids = new int[resolved.size()];
            int index = 0;
            for (int id : resolved) {
                ids[index++] = id;
            }
            return ids;
        }

        @Override
        public void writeJavaIngredientData(final PacketWrapper packet, final UserConnection user) {
            final int[] ids = this.resolveJavaItemIds(user);
            if (ids.length == 0) {
                packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:empty"));
                return;
            }
            if (ids.length == 1) {
                packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item"));
                packet.write(Types.VAR_INT, ids[0]);
                return;
            }
            packet.write(Types.VAR_INT, BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:composite"));
            packet.write(Types.VAR_INT, ids.length);
            final int itemDisplayId = BedrockProtocol.MAPPINGS.getJavaSlotDisplayId("minecraft:item");
            for (int id : ids) {
                packet.write(Types.VAR_INT, itemDisplayId);
                packet.write(Types.VAR_INT, id);
            }
        }

        @Override
        public ItemDescriptor withAmount(final int amount) {
            return new ItemTagDescriptor(this.itemTag, amount);
        }

    }

    record MolangDescriptor(String tagExpression, int molangVersion, int amount) implements ItemDescriptor {

        public MolangDescriptor(final String tagExpression, final int molangVersion) {
            this(tagExpression, molangVersion, 1);
        }

        @Override
        public ItemDescriptorType getType() {
            return ItemDescriptorType.MOLANG;
        }

        @Override
        public boolean matchesItem(final UserConnection user, final BedrockItem item) {
            return false;
        }

        @Override
        public ItemDescriptor withAmount(final int amount) {
            return new MolangDescriptor(this.tagExpression, this.molangVersion, amount);
        }

    }

}
