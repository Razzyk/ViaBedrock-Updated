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
package net.raphimc.viabedrock.api.model.container.dynamic;

import com.viaversion.nbt.tag.IntTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.util.Pair;

import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerID;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomItemTags;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class BundleContainer extends Container {

    private final FullContainerName containerName;
    private int selectedItem = -1;

    public BundleContainer(final UserConnection user, final FullContainerName containerName) {
        super(user, (byte) ContainerID.CONTAINER_ID_REGISTRY.getValue(), ContainerType.NONE, null, null, 64);
        this.containerName = containerName;
    }

    private BundleContainer(final UserConnection user, final FullContainerName containerName, final BedrockItem[] items) {
        super(user, (byte) ContainerID.CONTAINER_ID_REGISTRY.getValue(), ContainerType.NONE, null, null, items, Set.of());
        this.containerName = containerName;
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        return this.containerName;
    }

    @Override
    public Item getJavaItem(final int slot) {
        final Pair<Container, Integer> holdingContainer = this.findHoldingContainer();
        if (holdingContainer == null) {
            throw new IllegalStateException("Could not find bundle in any container");
        }

        return holdingContainer.key().getJavaItem(holdingContainer.value());
    }

    @Override
    public Item[] getJavaItems() {
        final Pair<Container, Integer> holdingContainer = this.findHoldingContainer();
        if (holdingContainer == null) {
            throw new IllegalStateException("Could not find bundle in any container");
        }

        return holdingContainer.key().getJavaItems();
    }

    @Override
    public boolean setItem(final int slot, final BedrockItem item) {
        return super.setItem(slot, item);
    }

    @Override
    public boolean setItems(BedrockItem[] items) {
        if (items.length != this.size()) {
            final BedrockItem[] newItems = this.getItems();
            System.arraycopy(items, 0, newItems, 0, Math.min(items.length, newItems.length));
            items = newItems;
        }
        return super.setItems(items);
    }

    @Override
    public int javaSlot(final int slot) {
        final Pair<Container, Integer> holdingContainer = this.findHoldingContainer();
        return holdingContainer == null ? -1 : holdingContainer.key().javaSlot(holdingContainer.value());
    }

    @Override
    public int bedrockSlot(final int slot) {
        final Pair<Container, Integer> holdingContainer = this.findHoldingContainer();
        return holdingContainer == null ? -1 : holdingContainer.key().bedrockSlot(holdingContainer.value());
    }

    @Override
    public byte javaContainerId() {
        final Pair<Container, Integer> holdingContainer = this.findHoldingContainer();
        if (holdingContainer == null) {
            throw new IllegalStateException("Could not find bundle in any container");
        }

        return holdingContainer.key().javaContainerId();
    }

    public Container javaHoldingContainer() {
        final Pair<Container, Integer> holdingContainer = this.findHoldingContainer();
        return holdingContainer == null ? null : holdingContainer.key();
    }

    public Item[] getJavaBundleItems() {
        return super.getJavaItems();
    }

    @Override
    public Container copy() {
        final BedrockItem[] itemsCopy = Arrays.copyOf(this.items, this.items.length);
        for (int i = 0; i < itemsCopy.length; i++) {
            itemsCopy[i] = itemsCopy[i].copy();
        }
        return new BundleContainer(this.user, this.containerName, itemsCopy);
    }

    public static BundleContainer fromItem(final UserConnection user, final BedrockItem item) {
        if (!isBundleItem(user, item)) {
            return null;
        }
        final FullContainerName name = storageContainerName(item);
        return name == null ? null : user.get(InventoryTracker.class).getDynamicContainer(name);
    }

    public static boolean isBundleItem(final UserConnection user, final BedrockItem item) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        final String identifier = user.get(ItemRewriter.class).getItems().inverse().get(item.identifier());
        return identifier != null && CustomItemTags.BUNDLE.equals(BedrockProtocol.MAPPINGS.getBedrockCustomItemTags().get(identifier));
    }

    public static FullContainerName storageContainerName(final BedrockItem item) {
        if (item == null || item.tag() == null) {
            return null;
        }
        final IntTag bundleIdTag = item.tag().getIntTag("bundle_id");
        return bundleIdTag == null ? null : new FullContainerName(ContainerEnumName.DynamicContainer, bundleIdTag.asInt());
    }

    public void toggleSelectedItem(final int index) {
        this.selectedItem = index == this.selectedItem || index < 0 || index >= this.occupiedSlots().size() ? -1 : index;
    }

    public BedrockItem selectedItem(final boolean useSelection) {
        final List<Integer> slots = this.occupiedSlots();
        if (slots.isEmpty()) {
            return BedrockItem.empty();
        }
        return this.getItem(this.selectedSlot(useSelection, slots));
    }

    public List<ItemStackRequestAction> insert(final Container source, final int sourceSlot) {
        final BedrockItem item = source.getItem(sourceSlot);
        if (item.isEmpty() || item.netId() == null) {
            return List.of();
        }
        final ItemRewriter rewriter = this.user.get(ItemRewriter.class);
        final String identifier = rewriter.getItems().inverse().get(item.identifier());
        if (identifier == null || identifier.equals("minecraft:shulker_box") || identifier.endsWith("_shulker_box")) {
            return List.of();
        }
        final Set<FullContainerName> visited = new HashSet<>();
        visited.add(this.containerName);
        final Weight itemWeight = this.itemWeight(item, visited);
        final Weight weight = this.weight(new HashSet<>());
        if (itemWeight == null || weight == null || itemWeight.numerator <= 0) {
            return List.of();
        }
        final int amount = Math.min(item.amount(), Math.max(0, Weight.ONE.subtract(weight).divideCount(itemWeight)));
        if (amount == 0) {
            return List.of();
        }
        final List<Integer> slots = this.occupiedSlots();
        int mergeIndex = -1;
        for (int index = slots.size() - 1; index >= 0; index--) {
            if (!this.getItem(slots.get(index)).isDifferent(item)) {
                mergeIndex = index;
                break;
            }
        }
        if (mergeIndex == -1 && slots.size() == this.size()) {
            return List.of();
        }
        if (mergeIndex != -1) {
            for (int index = mergeIndex; index < slots.size(); index++) {
                if (this.getItem(slots.get(index)).netId() == null) {
                    return List.of();
                }
            }
        } else if (!slots.isEmpty() && slots.get(slots.size() - 1) == this.size() - 1) {
            for (int index = 0; index < slots.size(); index++) {
                final int from = slots.get(index);
                if (from != index && this.getItem(from).netId() == null) {
                    return List.of();
                }
            }
        }
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final int destinationSlot;
        if (mergeIndex != -1) {
            for (int index = mergeIndex; index < slots.size() - 1; index++) {
                final int from = slots.get(index);
                final int to = slots.get(index + 1);
                final BedrockItem moving = this.getItem(from);
                final BedrockItem next = this.getItem(to);
                actions.add(new ItemStackRequestAction.SwapAction(this.requestSlotInfo(from, moving.netId()),
                        this.requestSlotInfo(to, next.netId())));
                this.setItem(from, next.copy());
                this.setItem(to, moving.copy());
            }
            destinationSlot = slots.get(slots.size() - 1);
        } else if (!slots.isEmpty() && slots.get(slots.size() - 1) == this.size() - 1) {
            for (int index = 0; index < slots.size(); index++) {
                final int from = slots.get(index);
                if (from == index) {
                    continue;
                }
                final BedrockItem moving = this.getItem(from);
                actions.add(new ItemStackRequestAction.PlaceAction(moving.amount(), this.requestSlotInfo(from, moving.netId()),
                        this.requestSlotInfo(index, 0)));
                this.setItem(index, moving.copy());
                this.setItem(from, BedrockItem.empty());
            }
            destinationSlot = slots.size();
        } else {
            destinationSlot = slots.isEmpty() ? 0 : slots.get(slots.size() - 1) + 1;
        }
        final BedrockItem previous = this.getItem(destinationSlot);
        final BedrockItem inserted = previous.isEmpty() ? item.copy() : previous.copy();
        inserted.setAmount(previous.amount() + amount);
        actions.add(new ItemStackRequestAction.PlaceAction(amount,
                source.requestSlotInfo(sourceSlot, item.netId()),
                this.requestSlotInfo(destinationSlot, previous.netIdOrZero())));
        this.setItem(destinationSlot, inserted);
        source.setItem(sourceSlot, this.itemAfterRemovingAmount(item, amount));
        this.selectedItem = -1;
        return actions;
    }

    public List<ItemStackRequestAction> extract(final Container destination, final int destinationSlot, final boolean useSelection) {
        final List<Integer> slots = this.occupiedSlots();
        if (slots.isEmpty()) {
            return List.of();
        }
        final int slot = this.selectedSlot(useSelection, slots);
        final BedrockItem extracted = this.getItem(slot);
        if (extracted.isEmpty() || extracted.netId() == null || !destination.getItem(destinationSlot).isEmpty()) {
            return List.of();
        }
        for (int next : slots) {
            if (next > slot && this.getItem(next).netId() == null) {
                return List.of();
            }
        }
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        actions.add(new ItemStackRequestAction.TakeAction(extracted.amount(), this.requestSlotInfo(slot, extracted.netId()),
                destination.requestSlotInfo(destinationSlot, 0)));
        destination.setItem(destinationSlot, extracted.copy());
        this.setItem(slot, BedrockItem.empty());
        int previous = slot;
        for (int next : slots) {
            if (next <= slot) {
                continue;
            }
            final BedrockItem moving = this.getItem(next);
            actions.add(new ItemStackRequestAction.PlaceAction(moving.amount(), this.requestSlotInfo(next, moving.netId()),
                    this.requestSlotInfo(previous, 0)));
            this.setItem(previous, moving.copy());
            this.setItem(next, BedrockItem.empty());
            previous = next;
        }
        this.selectedItem = -1;
        return actions;
    }

    private List<Integer> occupiedSlots() {
        final List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < this.size(); slot++) {
            if (!this.getItem(slot).isEmpty()) {
                slots.add(slot);
            }
        }
        return slots;
    }

    private int selectedSlot(final boolean useSelection, final List<Integer> slots) {
        final int index = useSelection && this.selectedItem >= 0 && this.selectedItem < slots.size() ? this.selectedItem : 0;
        return slots.get(slots.size() - index - 1);
    }

    private Weight weight(final Set<FullContainerName> visited) {
        if (!visited.add(this.containerName)) {
            return null;
        }
        Weight weight = Weight.ZERO;
        for (BedrockItem item : this.items) {
            if (!item.isEmpty()) {
                final Weight itemWeight = this.itemWeight(item, visited);
                if (itemWeight == null) {
                    return null;
                }
                weight = weight.add(itemWeight.multiply(item.amount()));
            }
        }
        visited.remove(this.containerName);
        return weight;
    }

    private Weight itemWeight(final BedrockItem item, final Set<FullContainerName> visited) {
        final FullContainerName name = storageContainerName(item);
        if (isBundleItem(this.user, item) && name == null) {
            return null;
        }
        if (name != null) {
            final BundleContainer nested = fromItem(this.user, item);
            final Weight nestedWeight = nested == null ? null : nested.weight(visited);
            return nestedWeight == null ? null : Weight.NESTED_BASE.add(nestedWeight);
        }
        final int stackSize = this.user.get(ItemRewriter.class).maxStackSize(item);
        return stackSize > 0 && stackSize <= 64 && 64 % stackSize == 0 ? new Weight(1, stackSize) : null;
    }

    private Pair<Container, Integer> findHoldingContainer() {
        final InventoryTracker inventoryTracker = this.user.get(InventoryTracker.class);

        int slot = this.findBundleInContainer(inventoryTracker.getInventoryContainer());
        if (slot != -1) {
            return new Pair<>(inventoryTracker.getInventoryContainer(), slot);
        }

        slot = this.findBundleInContainer(inventoryTracker.getCurrentContainer());
        if (slot != -1) {
            return new Pair<>(inventoryTracker.getCurrentContainer(), slot);
        }

        slot = this.findBundleInContainer(inventoryTracker.getOffhandContainer());
        if (slot != -1) {
            return new Pair<>(inventoryTracker.getOffhandContainer(), slot);
        }

        slot = this.findBundleInContainer(inventoryTracker.getArmorContainer());
        if (slot != -1) {
            return new Pair<>(inventoryTracker.getArmorContainer(), slot);
        }

        slot = this.findBundleInContainer(inventoryTracker.getHudContainer());
        if (slot != -1) {
            return new Pair<>(inventoryTracker.getHudContainer(), slot);
        }

        return null;
    }

    private int findBundleInContainer(final Container container) {
        if (container == null) {
            return -1;
        }

        final InventoryTracker tracker = this.user.get(InventoryTracker.class);
        final BedrockItem[] containerItems = container.getItems();
        for (int slot = 0; slot < containerItems.length; slot++) {
            final ArrayDeque<BedrockItem> pending = new ArrayDeque<>();
            final Set<FullContainerName> visited = new HashSet<>();
            pending.add(containerItems[slot]);
            while (!pending.isEmpty()) {
                final BedrockItem item = pending.removeFirst();
                if (!isBundleItem(this.user, item)) {
                    continue;
                }
                final FullContainerName name = storageContainerName(item);
                if (this.containerName.equals(name)) {
                    return slot;
                }
                if (name != null && visited.add(name)) {
                    final BundleContainer nested = tracker.getDynamicContainer(name);
                    if (nested != null) {
                        for (BedrockItem child : nested.items) {
                            if (!child.isEmpty()) {
                                pending.addLast(child);
                            }
                        }
                    }
                }
            }
        }

        return -1;
    }

    private record Weight(int numerator, int denominator) {

        private static final Weight ZERO = new Weight(0, 1);
        private static final Weight ONE = new Weight(1, 1);
        private static final Weight NESTED_BASE = new Weight(1, 16);

        private Weight add(final Weight other) {
            final long num = (long) this.numerator * other.denominator + (long) other.numerator * this.denominator;
            final long den = (long) this.denominator * other.denominator;
            return reduce(num, den);
        }

        private Weight subtract(final Weight other) {
            final long num = (long) this.numerator * other.denominator - (long) other.numerator * this.denominator;
            final long den = (long) this.denominator * other.denominator;
            return reduce(num, den);
        }

        private Weight multiply(final int factor) {
            return reduce((long) this.numerator * factor, this.denominator);
        }

        private int divideCount(final Weight divisor) {
            if (this.numerator <= 0 || divisor.numerator <= 0) {
                return 0;
            }
            return (int) (((long) this.numerator * divisor.denominator) / ((long) this.denominator * divisor.numerator));
        }

        private static Weight reduce(final long num, final long den) {
            final long gcd = gcd(Math.abs(num), den);
            return new Weight((int) (num / gcd), (int) (den / gcd));
        }

        private static long gcd(long a, long b) {
            while (b != 0) {
                final long t = a % b;
                a = b;
                b = t;
            }
            return a == 0 ? 1 : a;
        }

    }

}
