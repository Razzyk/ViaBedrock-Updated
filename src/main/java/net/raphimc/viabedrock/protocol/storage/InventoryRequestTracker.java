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
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;
import com.viaversion.viaversion.libs.fastutil.objects.ObjectIterator;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.api.model.container.CraftingGrid;
import net.raphimc.viabedrock.api.model.container.block.CraftingTableContainer;
import net.raphimc.viabedrock.api.model.container.dynamic.BundleContainer;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ComplexInventoryTransaction_Type;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerID;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.InventorySourceFlags;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.InventorySourceType;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.inventory.BedrockInventoryTransaction;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryActionData;
import net.raphimc.viabedrock.protocol.model.inventory.InventorySource;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryTransactionData;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.rewriter.InventoryTransactionRewriter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class InventoryRequestTracker extends StoredObject {

    private final Int2ObjectOpenHashMap<List<SlotChange>> requests = new Int2ObjectOpenHashMap<>();
    private final Queue<Runnable> queuedClicks = new ArrayDeque<>();
    private final Map<UUID, Integer> multiRecipes = new HashMap<>();
    private int requestIdCounter = -1;
    private boolean predicting;

    public InventoryRequestTracker(final UserConnection user) {
        super(user);
    }

    public int nextRequestId() {
        return this.requestIdCounter -= 2; // Bedrock seems to use negative odd numbers for request IDs
    }

    public void addRequest(final InventoryRequestStorage info) {
        final int requestId = info.requestInfo().requestId();
        this.requests.put(requestId, this.collectChanges(info));
        this.user().getChannel().eventLoop().schedule(() -> {
            if (this.user().getChannel().isActive()) {
                this.finishRequest(requestId, false);
            }
        }, 5, TimeUnit.SECONDS);
    }

    public void sendLegacyTransaction(final InventoryRequestStorage info) {
        final List<SlotChange> changes = this.collectChanges(info);
        final List<InventoryActionData> actions = new ArrayList<>();
        for (ItemStackRequestAction action : info.requestInfo().actions()) {
            if (action instanceof ItemStackRequestAction.DropAction drop) {
                final int slot = Byte.toUnsignedInt(drop.item().slot());
                final Container source = this.user().get(InventoryTracker.class).getContainerFromName(drop.item().container(), slot);
                for (SlotChange change : changes) {
                    if (change.container == source && change.container.bedrockSlotForStoredSlot(change.slot) == slot) {
                        final BedrockItem dropped = change.before.copy();
                        dropped.setAmount(drop.count());
                        actions.add(new InventoryActionData(
                            new InventorySource(InventorySourceType.World_Interaction, ContainerID.CONTAINER_ID_NONE.getValue(), InventorySourceFlags.No_Flag),
                            0, BedrockItem.empty(), dropped));
                        break;
                    }
                }
            }
        }
        for (SlotChange change : changes) {
            final InventorySource source = new InventorySource(InventorySourceType.Container_Inventory, change.container.containerId(), InventorySourceFlags.No_Flag);
            actions.add(new InventoryActionData(source, change.container.bedrockSlotForStoredSlot(change.slot), change.before, change.predicted));
        }
        if (!actions.isEmpty()) {
            final BedrockInventoryTransaction transaction = new BedrockInventoryTransaction(0, null, actions,
                ComplexInventoryTransaction_Type.NormalTransaction, new InventoryTransactionData.NormalTransactionData());
            final PacketWrapper packet = PacketWrapper.create(ServerboundBedrockPackets.INVENTORY_TRANSACTION, this.user());
            packet.write(this.user().get(InventoryTransactionRewriter.class).getInventoryTransactionType(), transaction);
            packet.sendToServer(BedrockProtocol.class);
        }
    }

    private List<SlotChange> collectChanges(final InventoryRequestStorage info) {
        final InventoryTracker inventory = this.user().get(InventoryTracker.class);
        final List<SlotChange> changes = new ArrayList<>();
        final Set<Container> recorded = new HashSet<>();
        this.recordChanges(changes, inventory.getHudContainer(), info.prevCursorContainer());
        recorded.add(inventory.getHudContainer());
        for (Container snapshot : info.prevContainers()) {
            final Container live = resolveLiveContainer(inventory, snapshot);
            if (live != null && recorded.add(live)) {
                this.recordChanges(changes, live, snapshot);
            }
        }
        return changes;
    }

    private static Container resolveLiveContainer(final InventoryTracker inventory, final Container snapshot) {
        if (snapshot instanceof BundleContainer bundle) {
            return inventory.getDynamicContainer(bundle.getFullContainerName(0));
        }
        final Container live = inventory.getContainerClientbound(snapshot.containerId(), null, null);
        return live instanceof InventoryContainer ? inventory.getInventoryContainer() : live;
    }

    private void recordChanges(final List<SlotChange> changes, final Container live, final Container snapshot) {
        for (int slot = 0; slot < Math.min(live.size(), snapshot.size()); slot++) {
            final BedrockItem before = snapshot.getStoredItem(slot);
            final BedrockItem predicted = live.getStoredItem(slot);
            if (before != predicted) {
                changes.add(new SlotChange(live, slot, before, predicted));
            }
        }
    }

    public boolean hasRequest(final int requestId) {
        return this.requests.containsKey(requestId);
    }

    public boolean hasQueuedClicks() {
        return !this.queuedClicks.isEmpty();
    }

    public void finishRequest(final int requestId, final boolean accepted) {
        final List<SlotChange> changes = this.requests.remove(requestId);
        if (changes == null) {
            return;
        }
        if (!accepted) {
            this.queuedClicks.clear();
            final InventoryTracker inventory = this.user().get(InventoryTracker.class);
            boolean hudRolledBack = false;
            boolean workbenchRolledBack = false;
            for (SlotChange change : changes) {
                final Container live = resolveLiveContainer(inventory, change.container);
                if (live == change.container && change.container.getStoredItem(change.slot) == change.predicted) {
                    change.container.setStoredItem(change.slot, change.before);
                    hudRolledBack |= change.container == inventory.getHudContainer();
                    workbenchRolledBack |= change.container instanceof CraftingTableContainer;
                }
            }
            if (hudRolledBack) {
                CraftingGrid.refreshPreview(this.user(), inventory.getHudContainer());
            }
            if (workbenchRolledBack && inventory.getCurrentContainer() instanceof CraftingTableContainer craftingTable) {
                CraftingGrid.refreshPreview(this.user(), craftingTable);
            }
            inventory.resyncJavaInventory();
        }
        final Container current = this.user().get(InventoryTracker.class).getCurrentContainer();
        if (current != null) {
            current.onRequestResponse(requestId, accepted);
        }
        while (this.requests.isEmpty() && !this.queuedClicks.isEmpty()) {
            this.runClick(this.queuedClicks.remove());
        }
    }

    public void onServerContainerClosed(final Container closedContainer) {
        this.queuedClicks.clear();
        if (closedContainer == null || closedContainer instanceof InventoryContainer) {
            return;
        }
        final ObjectIterator<Int2ObjectMap.Entry<List<SlotChange>>> iterator = this.requests.int2ObjectEntrySet().iterator();
        while (iterator.hasNext()) {
            final Int2ObjectMap.Entry<List<SlotChange>> entry = iterator.next();
            boolean belongsToClosed = false;
            for (SlotChange change : entry.getValue()) {
                if (change.container == closedContainer) {
                    belongsToClosed = true;
                    break;
                }
            }
            if (belongsToClosed) {
                iterator.remove();
            }
        }
    }

    public void clearMultiRecipes() {
        this.multiRecipes.clear();
    }

    public void putMultiRecipe(final UUID recipeId, final int networkId) {
        if (recipeId != null) {
            this.multiRecipes.put(recipeId, networkId);
        }
    }

    public Integer getMultiRecipeNetworkId(final UUID recipeId) {
        return recipeId == null ? null : this.multiRecipes.get(recipeId);
    }

    public void queueClick(final Runnable click) {
        if (this.requests.isEmpty()) {
            this.runClick(click);
        } else if (this.queuedClicks.size() < 32) {
            this.queuedClicks.add(click);
        }
    }

    public boolean isPredicting() {
        return this.predicting;
    }

    private void runClick(final Runnable click) {
        this.predicting = true;
        try {
            click.run();
        } finally {
            this.predicting = false;
        }
    }

    private record SlotChange(Container container, int slot, BedrockItem before, BedrockItem predicted) {
    }

}
