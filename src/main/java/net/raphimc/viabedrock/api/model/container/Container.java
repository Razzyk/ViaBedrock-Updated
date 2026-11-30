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
package net.raphimc.viabedrock.api.model.container;

import com.viaversion.nbt.tag.ByteTag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.dynamic.BundleContainer;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestSlotInfo;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;

public abstract class Container {

    protected final UserConnection user;
    protected final byte containerId;
    protected final ContainerType type;
    protected final TextComponent title;
    protected final BlockPosition position;
    protected final BedrockItem[] items;
    protected final Set<String> validBlockTags;
    private final Set<Short> dragSlots = new LinkedHashSet<>();
    private int dragMode = -1;

    public Container(final UserConnection user, final byte containerId, final ContainerType type, final TextComponent title, final BlockPosition position, final int size, final String... validBlockTags) {
        this.user = user;
        this.containerId = containerId;
        this.type = type;
        this.title = title;
        this.position = position;
        this.items = BedrockItem.emptyArray(size);
        this.validBlockTags = Set.of(validBlockTags);
    }

    protected Container(final UserConnection user, final byte containerId, final ContainerType type, final TextComponent title, final BlockPosition position, final BedrockItem[] items, final Set<String> validBlockTags) {
        this.user = user;
        this.containerId = containerId;
        this.type = type;
        this.title = title;
        this.position = position;
        this.items = items;
        this.validBlockTags = validBlockTags;
    }

    public abstract FullContainerName getFullContainerName(int slot);

    public boolean handleClick(final int revision, final short javaSlot, final byte button, final ContainerInput action) {
        if (javaSlot == -1) {
            return false;
        }

        final InventoryTracker inventoryTracker = this.user.get(InventoryTracker.class);
        final InventoryRequestTracker inventoryRequestTracker = this.user.get(InventoryRequestTracker.class);
        final ClickContext clickContext = new ClickContext(this, this.bedrockSlot(javaSlot), inventoryTracker, inventoryRequestTracker);

        if (action == ContainerInput.QUICK_CRAFT && (button & 3) != 2) {
            return this.handleDragStage(javaSlot, button);
        }
        if (action != ContainerInput.QUICK_CRAFT) {
            this.cancelDrag();
        }
        clickContext.prevContainers.add(this.copy());

        final List<ItemStackRequestAction> itemActions = switch (action) {
            case PICKUP -> this.handlePickupClick(clickContext, javaSlot, button);
            case SWAP -> this.singletonAction(this.handleSwapClick(clickContext, javaSlot, button));
            case QUICK_MOVE -> this.handleQuickMoveClick(clickContext, javaSlot);
            case THROW -> this.singletonAction(this.handleThrowClick(clickContext, javaSlot, button));
            case QUICK_CRAFT -> this.finishDrag(clickContext);
            case PICKUP_ALL -> this.collectMatchingItems(clickContext, button);
            default -> List.of();
        };

        if (itemActions.isEmpty()) {
            return false;
        }

        final ItemStackRequestInfo request = new ItemStackRequestInfo(
                clickContext.inventoryRequestTracker.nextRequestId(),
                itemActions,
                List.of(),
                TextProcessingEventOrigin.unknown
        );

        final InventoryRequestStorage prediction = new InventoryRequestStorage(request, revision, clickContext.prevCursorContainer, clickContext.prevContainers);
        if (this.user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            clickContext.inventoryRequestTracker.addRequest(prediction);
            PlayerActionPacketFactory.sendBedrockInventoryRequest(this.user, new ItemStackRequestInfo[] {request});
        } else {
            clickContext.inventoryRequestTracker.sendLegacyTransaction(prediction);
        }

        return true;
    }

    private List<ItemStackRequestAction> handlePickupClick(final ClickContext clickContext, final short javaSlot, final byte button) {
        Container container = clickContext.container;
        int bedrockSlot = clickContext.bedrockSlot;
        final BedrockItem cursorItem = clickContext.inventoryTracker.getHudContainer().getItem(0);

        if (javaSlot == -999) {
            return this.singletonAction(this.dropCursorItem(clickContext.inventoryTracker, button));
        }

        if (!(container instanceof InventoryContainer) && (javaSlot < 0 || javaSlot >= container.javaSize())) {
            final Container inventoryContainer = clickContext.inventoryTracker.getInventoryContainer();
            final int invSlot = inventoryContainer.bedrockSlot(javaSlot - container.javaSize() + 9); // Map to inventory slot
            if (invSlot < 0 || invSlot >= inventoryContainer.getItems().length) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Tried to handle click for " + container.type() + ", but slot was out of bounds (" + javaSlot + ")");
                return List.of();
            }

            bedrockSlot = invSlot;
            container = inventoryContainer;
            clickContext.container = container;
            clickContext.bedrockSlot = bedrockSlot;
            clickContext.prevContainers.add(container.copy()); // Store previous state of the inventory container
        }

        if (container instanceof InventoryContainer) {
            if (javaSlot >= 0 && javaSlot < 5) {
                final Container hudContainer = clickContext.inventoryTracker.getHudContainer();
                final int hudSlot = hudContainer.bedrockSlot(javaSlot);

                bedrockSlot = hudSlot;
                container = hudContainer;
                clickContext.container = container;
                clickContext.bedrockSlot = hudSlot;
                clickContext.prevContainers.add(container.copy());

            } else if (javaSlot >= 5 && javaSlot < 9) {
                // Armor slots
                final Container armorContainer = clickContext.inventoryTracker.getArmorContainer();
                final int armorSlot = armorContainer.bedrockSlot(javaSlot);

                bedrockSlot = armorSlot;
                container = armorContainer;
                clickContext.container = armorContainer;
                clickContext.bedrockSlot = armorSlot;
                clickContext.prevContainers.add(armorContainer.copy());
            } else if (javaSlot == 45) {
                // Offhand
                final Container offhandContainer = clickContext.inventoryTracker.getOffhandContainer();
                final int offhandSlot = offhandContainer.bedrockSlot(javaSlot);

                bedrockSlot = offhandSlot;
                container = offhandContainer;
                clickContext.container = offhandContainer;
                clickContext.bedrockSlot = offhandSlot;
                clickContext.prevContainers.add(offhandContainer.copy());
            }
        }

        if (!container.hasBedrockSlot(bedrockSlot)) {
            return List.of();
        }
        final BedrockItem item = container.getItem(bedrockSlot);
        final BundleContainer cursorBundle = BundleContainer.fromItem(this.user, cursorItem);
        if (cursorBundle != null && ((button == 0 && !item.isEmpty()) || (button == 1 && item.isEmpty()))) {
            clickContext.snapshot(cursorBundle);
            if (button == 0) {
                return container.canTakeItem(bedrockSlot, 1) ? cursorBundle.insert(container, bedrockSlot) : List.of();
            }
            final BedrockItem extracted = cursorBundle.selectedItem(false);
            return container.canPlaceItem(bedrockSlot, extracted, extracted.amount())
                    ? cursorBundle.extract(container, bedrockSlot, false) : List.of();
        }
        final BundleContainer slotBundle = BundleContainer.fromItem(this.user, item);
        if (slotBundle != null) {
            if (button == 0 && !cursorItem.isEmpty()) {
                clickContext.snapshot(slotBundle);
                return clickContext.inventoryTracker.getHudContainer().canTakeItem(0, 1)
                        ? slotBundle.insert(clickContext.inventoryTracker.getHudContainer(), 0) : List.of();
            }
            if (button == 1 && cursorItem.isEmpty()) {
                clickContext.snapshot(slotBundle);
                return clickContext.inventoryTracker.getHudContainer().canPlaceItem(0, slotBundle.selectedItem(true), slotBundle.selectedItem(true).amount())
                        ? slotBundle.extract(clickContext.inventoryTracker.getHudContainer(), 0, true) : List.of();
            }
            slotBundle.toggleSelectedItem(-1);
        }
        if (item.isEmpty() && cursorItem.isEmpty()) {
            return List.of();
        }

        if (cursorItem.isEmpty()) {
            return this.singletonAction(this.handlePickupTake(clickContext, container, bedrockSlot, button, item));
        }

        final ItemRewriter itemRewriter = this.user.get(ItemRewriter.class);

        if (this.isResultSlot(javaSlot)) {
            if (item.isEmpty() || item.isDifferent(cursorItem)) {
                return List.of();
            }
            final int maxStackSize = itemRewriter.maxStackSize(cursorItem);
            final int amountToTake = Math.min(item.amount(), maxStackSize - cursorItem.amount());
            if (amountToTake <= 0 || !container.canTakeItem(bedrockSlot, amountToTake)) {
                return List.of();
            }
            final BedrockItem finalCursorItem = this.copyStackWithAmount(cursorItem, cursorItem.amount() + amountToTake);
            clickContext.inventoryTracker.getHudContainer().setItem(0, finalCursorItem);
            container.setItem(bedrockSlot, this.itemAfterRemovingAmount(item, amountToTake));
            return this.singletonAction(new ItemStackRequestAction.TakeAction(
                    amountToTake,
                    slotInfo(container, bedrockSlot, item),
                    slotInfo(clickContext.inventoryTracker.getHudContainer(), 0, cursorItem)
            ));
        }

        if (item.isEmpty() || (!item.isDifferent(cursorItem) && item.amount() < container.maxStackSize(bedrockSlot, item))) {
            return this.singletonAction(this.handlePickupPlace(clickContext, container, bedrockSlot, button, cursorItem, item));
        }

        return this.singletonAction(this.handlePickupSwap(clickContext, container, bedrockSlot, cursorItem, item));
    }

    private ItemStackRequestAction handlePickupTake(final ClickContext clickContext, final Container container, final int bedrockSlot, final byte button, final BedrockItem item) {
        final int amountToTake = button == 0 ? item.amount() : (item.amount() + 1) / 2;
        if (!container.canTakeItem(bedrockSlot, amountToTake)) {
            return null;
        }

        final BedrockItem finalCursorItem = this.copyStackWithAmount(item, amountToTake);
        clickContext.inventoryTracker.getHudContainer().setItem(0, finalCursorItem);

        final BedrockItem finalContainerItem = this.itemAfterRemovingAmount(item, amountToTake);
        container.setItem(bedrockSlot, finalContainerItem);

        return new ItemStackRequestAction.TakeAction(
                amountToTake,
                slotInfo(container, bedrockSlot, finalCursorItem),
                new ItemStackRequestSlotInfo(clickContext.inventoryTracker.getHudContainer().getFullContainerName(0), (byte) 0, 0)
        );
    }

    private ItemStackRequestAction handlePickupPlace(final ClickContext clickContext, final Container container, final int bedrockSlot, final byte button, final BedrockItem cursorItem, final BedrockItem item) {
        final int amt = button == 0 ? cursorItem.amount() : 1;
        final int amountToPlace = item.isDifferent(cursorItem)
                ? Math.min(container.maxStackSize(bedrockSlot, cursorItem), amt)
                : Math.min(container.maxStackSize(bedrockSlot, item) - item.amount(), amt);
        if (amountToPlace <= 0 || !container.canPlaceItem(bedrockSlot, cursorItem, amountToPlace)) {
            return null;
        }

        final int containerNetId = item.netIdOrZero();
        BedrockItem finalContainerItem = item.copy();
        if (item.isDifferent(cursorItem)) {
            finalContainerItem = cursorItem.copy();
            finalContainerItem.setAmount(amountToPlace);
        } else {
            finalContainerItem.setAmount(item.amount() + amountToPlace);
        }
        container.setItem(bedrockSlot, finalContainerItem);

        final int cursorNetId = cursorItem.netIdOrZero();
        final BedrockItem finalCursorItem = this.itemAfterRemovingAmount(cursorItem, amountToPlace);
        clickContext.inventoryTracker.getHudContainer().setItem(0, finalCursorItem);

        return new ItemStackRequestAction.PlaceAction(
                amountToPlace,
                new ItemStackRequestSlotInfo(clickContext.inventoryTracker.getHudContainer().getFullContainerName(0), (byte) 0, cursorNetId),
                new ItemStackRequestSlotInfo(container.getFullContainerName(bedrockSlot), (byte) bedrockSlot, containerNetId)
        );
    }

    private ItemStackRequestAction handlePickupSwap(final ClickContext clickContext, final Container container, final int bedrockSlot, final BedrockItem cursorItem, final BedrockItem item) {
        final Container cursor = clickContext.inventoryTracker.getHudContainer();
        if (!container.canPlaceItem(bedrockSlot, cursorItem, cursorItem.amount())
                || !cursor.canPlaceItem(0, item, item.amount())
                || !container.canTakeItem(bedrockSlot, item.amount())
                || !cursor.canTakeItem(0, cursorItem.amount())) {
            return null;
        }
        final BedrockItem cursorCopy = cursorItem.copy();
        final BedrockItem itemCopy = item.copy();

        container.setItem(bedrockSlot, cursorCopy);
        cursor.setItem(0, itemCopy);

        return new ItemStackRequestAction.SwapAction(
                slotInfo(cursor, 0, cursorItem),
                slotInfo(container, bedrockSlot, item)
        );
    }

    private boolean handleDragStage(final short javaSlot, final byte button) {
        final int mode = (button >> 2) & 3;
        if ((button & 3) == 0) {
            this.dragSlots.clear();
            if (this.dragMode >= 0) {
                PlayerActionPacketFactory.sendCursorDrag(this.user, false);
            }
            this.dragMode = mode <= 1 ? mode : -1;
            if (this.dragMode >= 0) {
                PlayerActionPacketFactory.sendCursorDrag(this.user, true);
            }
            return this.dragMode >= 0;
        }
        if ((button & 3) == 1 && this.dragMode == mode && javaSlot >= 0 && this.dragSlots.size() < this.size() + 36) {
            this.dragSlots.add(javaSlot);
            return true;
        }
        return false;
    }

    private List<ItemStackRequestAction> finishDrag(final ClickContext context) {
        final int mode = this.dragMode;
        if (mode >= 0) {
            PlayerActionPacketFactory.sendCursorDrag(this.user, false);
        }
        this.dragMode = -1;
        final Container cursor = context.inventoryTracker.getHudContainer();
        final BedrockItem held = cursor.getItem(0);
        final List<SlotRef> destinations = new ArrayList<>();
        if (mode >= 0 && !held.isEmpty() && !BundleContainer.isBundleItem(this.user, held)) {
            for (short javaSlot : this.dragSlots) {
                final SlotRef ref = this.resolveJavaSlot(context.inventoryTracker, javaSlot);
                if (ref != null && !this.isResultSlot(javaSlot)) {
                    final BedrockItem item = ref.container().getItem(ref.bedrockSlot());
                    if ((item.isEmpty() || !item.isDifferent(held)) && ref.container().canPlaceItem(ref.bedrockSlot(), held, 1)) {
                        destinations.add(ref);
                    }
                }
            }
        }
        this.dragSlots.clear();
        if (destinations.isEmpty()) {
            return List.of();
        }

        final int perSlot = mode == 1 ? 1 : held.amount() / destinations.size();
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final Set<Container> tracked = new LinkedHashSet<>();
        int remaining = held.amount();
        for (SlotRef ref : destinations) {
            final Container destination = ref.container();
            final int slot = ref.bedrockSlot();
            final int limit = destination.maxStackSize(slot, held);
            final BedrockItem item = destination.getItem(slot);
            final int count = Math.min(remaining, Math.min(perSlot, limit - item.amount()));
            if (count <= 0 || !destination.canPlaceItem(slot, held, count)) {
                continue;
            }
            if (tracked.add(destination)) {
                context.prevContainers.add(destination.copy());
            }
            final BedrockItem placed = item.isEmpty() ? held.copy() : item.copy();
            placed.setAmount(item.amount() + count);
            destination.setItem(slot, placed);
            actions.add(new ItemStackRequestAction.PlaceAction(count, slotInfo(cursor, 0, held), slotInfo(destination, slot, item)));
            remaining -= count;
        }
        if (!actions.isEmpty()) {
            cursor.setItem(0, this.itemAfterRemovingAmount(held, held.amount() - remaining));
        }
        return actions;
    }

    private List<ItemStackRequestAction> collectMatchingItems(final ClickContext context, final byte button) {
        final Container cursor = context.inventoryTracker.getHudContainer();
        final BedrockItem held = cursor.getItem(0);
        if (held.isEmpty()) {
            return List.of();
        }
        final int limit = this.user.get(ItemRewriter.class).maxStackSize(held);
        final int slots = this.type == ContainerType.INVENTORY ? 46 : this.javaSize() + 36;
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final Set<Container> tracked = new LinkedHashSet<>();
        int total = held.amount();
        for (boolean includeFullStacks : new boolean[] {false, true}) {
            for (int offset = 0; offset < slots && total < limit; offset++) {
                final int javaSlot = button == 0 ? offset : slots - offset - 1;
                final SlotRef ref = this.resolveJavaSlot(context.inventoryTracker, javaSlot);
                if (ref == null || this.isResultSlot(javaSlot)) {
                    continue;
                }
                final Container source = ref.container();
                final int slot = ref.bedrockSlot();
                final BedrockItem item = source.getItem(slot);
                if (item.isEmpty() || item.isDifferent(held) || (!includeFullStacks && item.amount() == limit)
                        || !source.canTakeItem(slot, Math.min(item.amount(), limit - total))) {
                    continue;
                }
                if (tracked.add(source)) {
                    context.prevContainers.add(source.copy());
                }
                final int count = Math.min(item.amount(), limit - total);
                actions.add(new ItemStackRequestAction.TakeAction(count, slotInfo(source, slot, item), slotInfo(cursor, 0, held)));
                source.setItem(slot, this.itemAfterRemovingAmount(item, count));
                total += count;
            }
        }
        if (!actions.isEmpty()) {
            cursor.setItem(0, this.copyStackWithAmount(held, total));
        }
        return actions;
    }

    private boolean isResultSlot(final int javaSlot) {
        return switch (this.type) {
            case INVENTORY, WORKBENCH -> javaSlot == 0;
            case STONECUTTER -> javaSlot == 1;
            case ANVIL, FURNACE, BLAST_FURNACE, SMOKER, GRINDSTONE, CARTOGRAPHY, TRADE -> javaSlot == 2;
            case SMITHING_TABLE, LOOM -> javaSlot == 3;
            default -> false;
        };
    }

    public ItemStackRequestSlotInfo requestSlotInfo(final int slot, final int stackNetworkId) {
        return new ItemStackRequestSlotInfo(this.getFullContainerName(slot), (byte) slot, stackNetworkId);
    }

    private static ItemStackRequestSlotInfo slotInfo(final Container container, final int slot, final BedrockItem item) {
        return new ItemStackRequestSlotInfo(container.getFullContainerName(slot), (byte) slot, item.netIdOrZero());
    }

    private ItemStackRequestAction handleSwapClick(final ClickContext clickContext, final short javaSlot, final byte button) {
        if ((button < 0 || button > 8) && button != 40) {
            return null;
        }
        if (this.isResultSlot(javaSlot) && this.type != ContainerType.FURNACE
                && this.type != ContainerType.BLAST_FURNACE && this.type != ContainerType.SMOKER) {
            return null;
        }

        final SlotRef source = this.resolveJavaSlot(clickContext.inventoryTracker, javaSlot);
        if (source == null) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Tried to handle swap for " + this.type + ", but slot was out of bounds (" + javaSlot + ")");
            return null;
        }

        final Container targetContainer = button == 40
            ? clickContext.inventoryTracker.getOffhandContainer()
            : clickContext.inventoryTracker.getInventoryContainer();
        final int targetSlot = button == 40 ? 0 : button;
        if (source.container() == targetContainer && source.bedrockSlot() == targetSlot) {
            return null;
        }

        final BedrockItem item = source.container().getItem(source.bedrockSlot()).copy();
        final BedrockItem targetItem = targetContainer.getItem(targetSlot).copy();
        if (item.isEmpty() && targetItem.isEmpty()) {
            return null;
        }
        if (!source.container().canPlaceItem(source.bedrockSlot(), targetItem, targetItem.amount())
                || !targetContainer.canPlaceItem(targetSlot, item, item.amount())
                || (!item.isEmpty() && !source.container().canTakeItem(source.bedrockSlot(), item.amount()))
                || (!targetItem.isEmpty() && !targetContainer.canTakeItem(targetSlot, targetItem.amount()))) {
            return null;
        }

        if (source.container() != this) {
            clickContext.prevContainers.add(source.container().copy());
        }
        if (targetContainer != this && targetContainer != source.container()) {
            clickContext.prevContainers.add(targetContainer.copy());
        }

        source.container().setItem(source.bedrockSlot(), targetItem);
        targetContainer.setItem(targetSlot, item);

        if (targetItem.isEmpty()) {
            return new ItemStackRequestAction.PlaceAction(
                    item.amount(),
                    new ItemStackRequestSlotInfo(source.container().getFullContainerName(source.bedrockSlot()), (byte) source.bedrockSlot(), item.netIdOrZero()),
                    new ItemStackRequestSlotInfo(targetContainer.getFullContainerName(targetSlot), (byte) targetSlot, 0)
            );
        } else if (item.isEmpty()) {
            return new ItemStackRequestAction.PlaceAction(
                    targetItem.amount(),
                    new ItemStackRequestSlotInfo(targetContainer.getFullContainerName(targetSlot), (byte) targetSlot, targetItem.netIdOrZero()),
                    new ItemStackRequestSlotInfo(source.container().getFullContainerName(source.bedrockSlot()), (byte) source.bedrockSlot(), 0)
            );
        }

        return new ItemStackRequestAction.SwapAction(
                new ItemStackRequestSlotInfo(targetContainer.getFullContainerName(targetSlot), (byte) targetSlot, targetItem.netIdOrZero()),
                new ItemStackRequestSlotInfo(source.container().getFullContainerName(source.bedrockSlot()), (byte) source.bedrockSlot(), item.netIdOrZero())
        );
    }

    private List<ItemStackRequestAction> handleQuickMoveClick(final ClickContext clickContext, final short javaSlot) {
        final SlotRef source = this.resolveJavaSlot(clickContext.inventoryTracker, javaSlot);
        if (source == null) {
            return List.of();
        }

        BedrockItem sourceItem = source.container().getItem(source.bedrockSlot());
        if (sourceItem.isEmpty() || !source.container().canTakeItem(source.bedrockSlot(), sourceItem.amount())) {
            return List.of();
        }

        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final Set<Container> tracked = new LinkedHashSet<>();
        tracked.add(this);
        final List<QuickMoveRange> ranges = this.quickMoveRanges(javaSlot, source);
        for (boolean mergePass : new boolean[]{true, false}) {
            for (QuickMoveRange range : ranges) {
                final int start = range.backwards() ? range.endJavaSlot() - 1 : range.startJavaSlot();
                final int end = range.backwards() ? range.startJavaSlot() - 1 : range.endJavaSlot();
                final int step = range.backwards() ? -1 : 1;
                for (int javaDestSlot = start; javaDestSlot != end && !sourceItem.isEmpty(); javaDestSlot += step) {
                    final int bedrockDestSlot = range.container().bedrockSlot(javaDestSlot);
                    if (!range.container().hasBedrockSlot(bedrockDestSlot)
                        || (source.container() == range.container() && source.bedrockSlot() == bedrockDestSlot)) {
                        continue;
                    }
                    final int destMaxStackSize = range.container().maxStackSize(bedrockDestSlot, sourceItem);
                    final BedrockItem destinationItem = range.container().getItem(bedrockDestSlot);
                    if (mergePass) {
                        if (destinationItem == null || destinationItem.isEmpty() || destinationItem.isDifferent(sourceItem) || destinationItem.amount() >= destMaxStackSize) {
                            continue;
                        }
                    } else if (destinationItem != null && !destinationItem.isEmpty()) {
                        continue;
                    }

                    final int amountToMove = mergePass
                            ? Math.min(sourceItem.amount(), destMaxStackSize - destinationItem.amount())
                            : Math.min(sourceItem.amount(), destMaxStackSize);
                    if (amountToMove <= 0 || !range.container().canPlaceItem(bedrockDestSlot, sourceItem, amountToMove)) {
                        continue;
                    }

                    final int destNetId = destinationItem != null && !destinationItem.isEmpty() ? destinationItem.netIdOrZero() : 0;

                    if (tracked.add(source.container())) {
                        clickContext.prevContainers.add(source.container().copy());
                    }
                    if (tracked.add(range.container())) {
                        clickContext.prevContainers.add(range.container().copy());
                    }
                    actions.add(new ItemStackRequestAction.PlaceAction(
                            amountToMove,
                            new ItemStackRequestSlotInfo(source.container().getFullContainerName(source.bedrockSlot()), (byte) source.bedrockSlot(), sourceItem.netIdOrZero()),
                            new ItemStackRequestSlotInfo(range.container().getFullContainerName(bedrockDestSlot), (byte) bedrockDestSlot, destNetId)
                    ));

                    final BedrockItem newSourceItem = this.itemAfterRemovingAmount(sourceItem, amountToMove);
                    source.container().setItem(source.bedrockSlot(), newSourceItem);
                    if (destinationItem == null || destinationItem.isEmpty()) {
                        final BedrockItem newDestinationItem = sourceItem.copy();
                        newDestinationItem.setAmount(amountToMove);
                        range.container().setItem(bedrockDestSlot, newDestinationItem);
                    } else {
                        final BedrockItem newDestinationItem = destinationItem.copy();
                        newDestinationItem.setAmount(destinationItem.amount() + amountToMove);
                        range.container().setItem(bedrockDestSlot, newDestinationItem);
                    }
                    sourceItem = newSourceItem;
                }
            }
        }

        return actions;
    }

    private ItemStackRequestAction handleThrowClick(final ClickContext clickContext, final short javaSlot, final byte button) {
        if (javaSlot == -999) {
            return this.dropCursorItem(clickContext.inventoryTracker, button);
        }

        final SlotRef source = this.resolveJavaSlot(clickContext.inventoryTracker, javaSlot);
        if (source == null) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Tried to handle throw for " + this.type + ", but slot was out of bounds (" + javaSlot + ")");
            return null;
        }

        final BedrockItem item = source.container().getItem(source.bedrockSlot());
        if (item.isEmpty()) {
            return null;
        }

        final int amountToDrop = button == 0 ? 1 : item.amount();
        if (!source.container().canDiscardItem(source.bedrockSlot(), amountToDrop)) {
            return null;
        }

        if (source.container() != this) {
            clickContext.prevContainers.add(source.container().copy());
        }

        final BedrockItem finalContainerItem = this.itemAfterRemovingAmount(item, amountToDrop);
        source.container().setItem(source.bedrockSlot(), finalContainerItem);

        return new ItemStackRequestAction.DropAction(
                amountToDrop,
                new ItemStackRequestSlotInfo(source.container().getFullContainerName(source.bedrockSlot()), (byte) source.bedrockSlot(), item.netIdOrZero()),
                false
        );
    }

    private ItemStackRequestAction dropCursorItem(final InventoryTracker inventoryTracker, final byte button) {
        final BedrockItem cursorItem = inventoryTracker.getHudContainer().getItem(0);
        if (cursorItem.isEmpty()) {
            return null;
        }

        final int amountToDrop = button == 0 ? cursorItem.amount() : 1;
        if (!inventoryTracker.getHudContainer().canDiscardItem(0, amountToDrop)) {
            return null;
        }
        inventoryTracker.getHudContainer().setItem(0, this.itemAfterRemovingAmount(cursorItem, amountToDrop));

        return new ItemStackRequestAction.DropAction(
                amountToDrop,
                new ItemStackRequestSlotInfo(inventoryTracker.getHudContainer().getFullContainerName(0), (byte) 0, cursorItem.netIdOrZero()),
                false
        );
    }

    protected ItemStackRequestAction dropItem(final Container container, final int bedrockSlot, final int amountToDrop) {
        final BedrockItem item = container.getItem(bedrockSlot);
        if (item.isEmpty()) {
            return null;
        }

        final BedrockItem finalContainerItem = this.itemAfterRemovingAmount(item, amountToDrop);
        container.setItem(bedrockSlot, finalContainerItem);

        return new ItemStackRequestAction.DropAction(
                amountToDrop,
                new ItemStackRequestSlotInfo(container.getFullContainerName(bedrockSlot), (byte) bedrockSlot, item.netIdOrZero()),
                false
        );
    }

    private List<ItemStackRequestAction> singletonAction(final ItemStackRequestAction action) {
        return action == null ? List.of() : List.of(action);
    }

    // TODO: Move this to per-class override?
    protected List<QuickMoveRange> quickMoveRanges(final short javaSlot, final SlotRef source) {
        final InventoryTracker inventoryTracker = this.user.get(InventoryTracker.class);
        final InventoryContainer inventory = inventoryTracker.getInventoryContainer();
        if (this instanceof InventoryContainer) {
            final List<QuickMoveRange> ranges = new ArrayList<>();
            if (javaSlot >= 9 && javaSlot < 45) {
                final QuickMoveRange equipmentRange = this.equipmentQuickMoveRange(source, inventoryTracker);
                if (equipmentRange != null) {
                    ranges.add(equipmentRange);
                }
            }

            if (javaSlot >= 9 && javaSlot < 36) {
                ranges.add(new QuickMoveRange(inventory, 36, 45, false));
            } else if (javaSlot >= 36 && javaSlot < 45) {
                ranges.add(new QuickMoveRange(inventory, 9, 36, false));
            } else {
                ranges.add(new QuickMoveRange(inventory, 9, 45, false));
            }
            return ranges;
        }

        if (source.container() != inventory && source.container() != inventoryTracker.getArmorContainer() && source.container() != inventoryTracker.getOffhandContainer()) {
            return List.of(
                    new QuickMoveRange(inventory, 36, 45, true),
                    new QuickMoveRange(inventory, 9, 36, true)
            );
        }

        return switch (this.type) {
            case FURNACE, BLAST_FURNACE, SMOKER -> {
                final boolean fuel = this.user.get(ItemRewriter.class).isFurnaceFuel(source.container().getItem(source.bedrockSlot()));
                yield fuel
                    ? List.of(new QuickMoveRange(this, 1, 2, false), new QuickMoveRange(this, 0, 1, false))
                    : List.of(new QuickMoveRange(this, 0, 1, false));
            }
            case BREWING_STAND -> {
                final String identifier = this.user.get(ItemRewriter.class).getItems().inverse().get(source.container().getItem(source.bedrockSlot()).identifier());
                if ("minecraft:blaze_powder".equals(identifier)) {
                    yield List.of(new QuickMoveRange(this, 4, 5, false), new QuickMoveRange(this, 3, 4, false));
                }
                if ("minecraft:potion".equals(identifier) || "minecraft:splash_potion".equals(identifier)
                    || "minecraft:lingering_potion".equals(identifier) || "minecraft:glass_bottle".equals(identifier)) {
                    yield List.of(new QuickMoveRange(this, 0, 3, false));
                }
                yield List.of(new QuickMoveRange(this, 3, 4, false));
            }
            case BEACON -> List.of(new QuickMoveRange(this, 0, 1, false));
            case ANVIL -> List.of(new QuickMoveRange(this, 0, 2, false));
            case ENCHANTMENT -> List.of(new QuickMoveRange(this, 0, 2, false));
            case SMITHING_TABLE -> List.of(new QuickMoveRange(this, 0, 3, false));
            case STONECUTTER -> List.of(new QuickMoveRange(this, 0, 1, false));
            case LOOM -> List.of(new QuickMoveRange(this, 0, 3, false));
            case CARTOGRAPHY -> List.of(new QuickMoveRange(this, 0, 2, false));
            case WORKBENCH -> List.of(new QuickMoveRange(this, 1, 10, false));
            case GRINDSTONE -> List.of(new QuickMoveRange(this, 0, 2, false));
            case CRAFTER -> List.of(new QuickMoveRange(this, 0, 9, false));
            default -> List.of(new QuickMoveRange(this, 0, this.size(), false));
        };
    }

    private QuickMoveRange equipmentQuickMoveRange(final SlotRef source, final InventoryTracker inventoryTracker) {
        final BedrockItem item = source.container().getItem(source.bedrockSlot());
        final int javaSlot = this.equipmentJavaSlot(item);
        if (javaSlot >= 5 && javaSlot < 9) {
            final Container armorContainer = inventoryTracker.getArmorContainer();
            final int bedrockSlot = armorContainer.bedrockSlot(javaSlot);
            return armorContainer.getItem(bedrockSlot).isEmpty() ? new QuickMoveRange(armorContainer, javaSlot, javaSlot + 1, false) : null;
        }
        if (javaSlot == 45) {
            final Container offhandContainer = inventoryTracker.getOffhandContainer();
            return offhandContainer.getItem(0).isEmpty() ? new QuickMoveRange(offhandContainer, 45, 46, false) : null;
        }
        return null;
    }

    private int equipmentJavaSlot(final BedrockItem item) {
        if (item.isEmpty()) {
            return -1;
        }

        final String identifier = this.user.get(ItemRewriter.class).getItems().inverse().get(item.identifier());
        if (identifier == null) {
            return -1;
        }

        final String name = identifier.startsWith("minecraft:") ? identifier.substring("minecraft:".length()) : identifier;
        if (name.endsWith("_helmet") || name.endsWith("_skull") || name.endsWith("_head") || name.equals("carved_pumpkin")) {
            return 5;
        }
        if (name.endsWith("_chestplate") || name.equals("elytra")) {
            return 6;
        }
        if (name.endsWith("_leggings")) {
            return 7;
        }
        if (name.endsWith("_boots")) {
            return 8;
        }
        if (name.equals("shield")) {
            return 45;
        }
        return -1;
    }

    protected SlotRef resolveJavaSlot(final InventoryTracker inventoryTracker, final int javaSlot) {
        if (javaSlot < 0) {
            return null;
        }

        final Container container = this;
        final int bedrockSlot = this.bedrockSlot(javaSlot);

        if (!(container instanceof InventoryContainer) && javaSlot >= container.javaSize()) {
            final Container inventoryContainer = inventoryTracker.getInventoryContainer();
            final int invSlot = inventoryContainer.bedrockSlot(javaSlot - container.javaSize() + 9);
            if (invSlot < 0 || invSlot >= inventoryContainer.getItems().length) {
                return null;
            }
            return new SlotRef(inventoryContainer, invSlot);
        }

        if (container instanceof InventoryContainer) {
            if (javaSlot >= 0 && javaSlot < 5) {
                final Container hudContainer = inventoryTracker.getHudContainer();
                return new SlotRef(hudContainer, hudContainer.bedrockSlot(javaSlot));
            } else if (javaSlot >= 5 && javaSlot < 9) {
                final Container armorContainer = inventoryTracker.getArmorContainer();
                return new SlotRef(armorContainer, armorContainer.bedrockSlot(javaSlot));
            } else if (javaSlot == 45) {
                final Container offhandContainer = inventoryTracker.getOffhandContainer();
                return new SlotRef(offhandContainer, offhandContainer.bedrockSlot(javaSlot));
            }
        }

        return container.hasBedrockSlot(bedrockSlot) ? new SlotRef(container, bedrockSlot) : null;
    }

    private BedrockItem copyStackWithAmount(final BedrockItem item, final int amount) {
        final BedrockItem copy = item.copy();
        copy.setAmount(amount);
        return copy;
    }

    protected BedrockItem itemAfterRemovingAmount(final BedrockItem item, final int amountToRemove) {
        if (amountToRemove >= item.amount()) {
            return BedrockItem.empty();
        }

        final BedrockItem copy = item.copy();
        copy.setAmount(item.amount() - amountToRemove);
        return copy;
    }

    public void cancelDrag() {
        if (this.dragMode >= 0) {
            PlayerActionPacketFactory.sendCursorDrag(this.user, false);
            this.dragMode = -1;
            this.dragSlots.clear();
        }
    }

    public boolean handleButtonClick(final int button) {
        return false;
    }

    public void selectBundleItem(final short javaSlot, final int selectedItem) {
        final SlotRef slot = this.resolveJavaSlot(this.user.get(InventoryTracker.class), javaSlot);
        if (slot != null) {
            final BundleContainer bundle = BundleContainer.fromItem(this.user, slot.container().getItem(slot.bedrockSlot()));
            if (bundle != null) {
                bundle.toggleSelectedItem(selectedItem);
            }
        }
    }

    public void beginClose() {
    }

    public boolean isClosing() {
        return false;
    }

    public void onRequestResponse(final int requestId, final boolean accepted) {
    }

    protected int maxStackSize(final int slot, final BedrockItem item) {
        return this.user.get(ItemRewriter.class).maxStackSize(item);
    }

    public boolean canPlaceItem(final int slot, final BedrockItem item, final int amount) {
        if (!this.hasBedrockSlot(slot) || item == null || amount < 0 || amount > item.amount()) {
            return false;
        }
        if (item.isEmpty()) {
            return true;
        }
        final int lockMode = itemLockMode(item);
        if (lockMode == 1 || (lockMode == 2 && !this.isPlayerContainer())) {
            return false;
        }
        final BedrockItem existing = this.getItem(slot);
        final int max = this.maxStackSize(slot, item);
        return existing.isEmpty() ? amount <= max : existing.amount() + amount <= max;
    }

    public boolean canTakeItem(final int slot, final int amount) {
        if (!this.hasBedrockSlot(slot) || amount <= 0) {
            return false;
        }
        final BedrockItem item = this.getItem(slot);
        return !item.isEmpty() && amount <= item.amount() && itemLockMode(item) != 1;
    }

    public boolean canDiscardItem(final int slot, final int amount) {
        return this.canTakeItem(slot, amount) && itemLockMode(this.getItem(slot)) == 0;
    }

    public static int itemLockMode(final BedrockItem item) {
        if (item == null || item.isEmpty() || item.tag() == null) {
            return 0;
        }
        return item.tag().get("minecraft:item_lock") instanceof ByteTag lockTag ? lockTag.asByte() : 0;
    }

    private boolean isPlayerContainer() {
        return this instanceof InventoryContainer
                || this instanceof BundleContainer
                || this.type == ContainerType.HUD
                || this.type == ContainerType.ARMOR
                || this.type == ContainerType.HAND;
    }

    public void clearItems() {
        for (int i = 0; i < this.items.length; i++) {
            this.items[i] = BedrockItem.empty();
        }
    }

    public Item getJavaItem(final int slot) {
        return this.user.get(ItemRewriter.class).javaItem(this.getItem(slot));
    }

    public Item[] getJavaItems() {
        return this.user.get(ItemRewriter.class).javaItems(this.items);
    }

    public BedrockItem getItem(final int bedrockSlot) {
        return this.getStoredItem(this.storageSlot(bedrockSlot));
    }

    protected int storageSlot(final int bedrockSlot) {
        return bedrockSlot;
    }

    public final boolean hasBedrockSlot(final int bedrockSlot) {
        final int slot = this.storageSlot(bedrockSlot);
        return slot >= 0 && slot < this.items.length;
    }

    public final BedrockItem getStoredItem(final int slot) {
        return this.items[slot];
    }

    public final int bedrockSlotForStoredSlot(final int slot) {
        return this.storageSlot(slot) == slot ? slot : this.bedrockSlot(slot);
    }

    public BedrockItem[] getItems() {
        return Arrays.copyOf(this.items, this.items.length);
    }

    public boolean setItem(final int bedrockSlot, final BedrockItem item) {
        if (!this.hasBedrockSlot(bedrockSlot)) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Tried to set item for " + this.type + ", but slot was out of bounds (" + bedrockSlot + ")");
            return false;
        }

        this.setStoredItem(this.storageSlot(bedrockSlot), item);
        return true;
    }

    public final void setStoredItem(final int slot, final BedrockItem item) {
        final BedrockItem oldItem = this.items[slot];
        this.items[slot] = item;
        if (!oldItem.equals(item)) {
            this.onSlotChanged(slot, oldItem, item);
        }
    }

    public boolean setItems(final BedrockItem[] items) {
        if (items.length != this.items.length) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Tried to set items for " + this.type + ", but items array length was not correct (" + items.length + " != " + this.items.length + ")");
            return false;
        }

        for (int slot = 0; slot < items.length; slot++) {
            this.setStoredItem(slot, items[slot]);
        }
        return true;
    }

    public int javaSlot(final int bedrockSlot) {
        return bedrockSlot;
    }

    public int bedrockSlot(final int javaSlot) {
        return javaSlot;
    }

    public byte javaContainerId() {
        return this.containerId();
    }

    public int javaSize() {
        return this.items.length;
    }

    public int size() {
        return this.items.length;
    }

    public byte containerId() {
        return this.containerId;
    }

    public ContainerType type() {
        return this.type;
    }

    public TextComponent title() {
        return this.title;
    }

    public BlockPosition position() {
        return this.position;
    }

    public boolean isValidBlockTag(final String tag) {
        if (tag == null) {
            return false;
        } else {
            return this.validBlockTags.contains(tag);
        }
    }

    protected void onSlotChanged(final int javaSlot, final BedrockItem oldItem, final BedrockItem newItem) {
    }

    public Container copy() { // TODO: This probably isnt the best way to do this
        final BedrockItem[] itemsCopy = Arrays.copyOf(this.items, this.items.length);
        return new Container(this.user, this.containerId, this.type, this.title, this.position, itemsCopy, this.validBlockTags) {
            @Override
            public FullContainerName getFullContainerName(final int slot) {
                return Container.this.getFullContainerName(slot);
            }
        };
    }

    public short translateContainerData(final int containerData) {
        ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "translateContainerData not implemented for container type: " + this.type);
        return -1;
    }

    private static final class ClickContext {
        private Container container;
        private int bedrockSlot;
        private final InventoryTracker inventoryTracker;
        private final InventoryRequestTracker inventoryRequestTracker;
        private final List<Container> prevContainers = new ArrayList<>();
        private final Container prevCursorContainer;

        private ClickContext(final Container container, final int bedrockSlot, final InventoryTracker inventoryTracker, final InventoryRequestTracker inventoryRequestTracker) {
            this.container = container;
            this.bedrockSlot = bedrockSlot;
            this.inventoryTracker = inventoryTracker;
            this.inventoryRequestTracker = inventoryRequestTracker;
            this.prevCursorContainer = inventoryTracker.getHudContainer().copy();
        }

        private void snapshot(final Container target) {
            if (target != null && !this.prevContainers.contains(target)) {
                this.prevContainers.add(target.copy());
            }
        }
    }

    protected record SlotRef(Container container, int bedrockSlot) {
    }

    public record QuickMoveRange(Container container, int startJavaSlot, int endJavaSlot, boolean backwards) {
    }

}
