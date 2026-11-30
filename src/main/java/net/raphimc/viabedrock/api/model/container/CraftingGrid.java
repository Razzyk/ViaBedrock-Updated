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

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestSlotInfo;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptorType;
import net.raphimc.viabedrock.protocol.model.recipe.ShapedRecipe;
import net.raphimc.viabedrock.protocol.model.recipe.ShapelessRecipe;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.CraftingDataStorage;
import net.raphimc.viabedrock.protocol.storage.CraftingDataTracker;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;

import java.util.ArrayList;
import java.util.List;

public final class CraftingGrid {

    public static void refreshPreview(final UserConnection user, final Container grid) {
        final CraftingDataStorage recipe = user.get(CraftingDataTracker.class).getRecipeData(grid, "crafting_table");
        grid.setItem(grid.bedrockSlot(0), result(recipe));
    }

    public static void sendPreviewSlot(final UserConnection user, final Container grid) {
        final PacketWrapper previewSlot = PacketWrapper.create(ClientboundPackets26_3.CONTAINER_SET_SLOT, user);
        previewSlot.write(Types.VAR_INT, Byte.toUnsignedInt(grid.javaContainerId()));
        previewSlot.write(Types.VAR_INT, 0);
        previewSlot.write(Types.SHORT, (short) 0);
        previewSlot.write(VersionedTypes.V26_3.item, grid.getJavaItem(grid.bedrockSlot(0)));
        previewSlot.send(BedrockProtocol.class);
    }

    public static boolean take(final UserConnection user, final Container grid, final int inputs,
                               final int revision, final ContainerInput action) {
        return take(user, grid, inputs, revision, (byte) 0, action);
    }

    public static boolean take(final UserConnection user, final Container grid, final int inputs,
                               final int revision, final byte button, final ContainerInput action) {
        if ((action != ContainerInput.PICKUP && action != ContainerInput.QUICK_MOVE
            && action != ContainerInput.THROW && action != ContainerInput.SWAP)
            || !user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            return false;
        }
        final CraftingDataTracker recipes = user.get(CraftingDataTracker.class);
        final CraftingDataStorage recipe = recipes.getRecipeData(grid, "crafting_table");
        final BedrockItem result = result(recipe);
        final ItemRewriter itemRewriter = user.get(ItemRewriter.class);
        final String resultIdentifier = itemRewriter.getItems().inverse().get(result.identifier());
        if (result.isEmpty() || resultIdentifier == null) {
            return false;
        }

        final InventoryTracker inventory = user.get(InventoryTracker.class);
        final Container cursor = inventory.getHudContainer();
        final Container playerInventory = inventory.getInventoryContainer();
        final Container offhand = inventory.getOffhandContainer();
        final int maxStackSize = itemRewriter.maxStackSize(result);
        final Container previousCursor = cursor.copy();
        final Container previousPlayerInventory = playerInventory.copy();
        final List<Container> previousContainers = new ArrayList<>();
        previousContainers.add(grid.copy());
        if (action == ContainerInput.QUICK_MOVE) {
            previousContainers.add(previousPlayerInventory);
        } else if (action == ContainerInput.SWAP) {
            if (button == 40) {
                previousContainers.add(offhand.copy());
            } else if (button >= 0 && button <= 8) {
                previousContainers.add(previousPlayerInventory);
            } else {
                return false;
            }
        }
        final InventoryRequestTracker requests = user.get(InventoryRequestTracker.class);
        final int requestId = requests.nextRequestId();
        final ItemStackRequestSlotInfo output = new ItemStackRequestSlotInfo(
            new FullContainerName(ContainerEnumName.CreatedOutputContainer, null), (byte) grid.bedrockSlot(0), requestId);

        final int maxCraftsByInputs = maxCraftsFromGrid(grid, inputs);
        if (maxCraftsByInputs <= 0) {
            return false;
        }

        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final int craftCount;
        if (action == ContainerInput.THROW) {
            craftCount = 1;
            addConsumeActions(grid, inputs, 1, actions);
            actions.add(new ItemStackRequestAction.DropAction(result.amount(), output, false));
        } else if (action == ContainerInput.PICKUP) {
            final BedrockItem previousCursorItem = cursor.getItem(0);
            if (!canFit(previousCursorItem, result, maxStackSize)) {
                return false;
            }
            craftCount = 1;
            addConsumeActions(grid, inputs, 1, actions);
            actions.add(new ItemStackRequestAction.TakeAction(result.amount(), output,
                slot(cursor, 0, previousCursorItem.netIdOrZero())));
            final BedrockItem combined = previousCursorItem.isEmpty() ? result.copy() : previousCursorItem.copy();
            if (!previousCursorItem.isEmpty()) {
                combined.setAmount(previousCursorItem.amount() + result.amount());
            }
            cursor.setItem(0, combined);
        } else if (action == ContainerInput.SWAP) {
            final Container destContainer = button == 40 ? offhand : playerInventory;
            final int destSlot = button == 40 ? 0 : button;
            final BedrockItem destItem = destContainer.getItem(destSlot);
            if (!canFit(destItem, result, maxStackSize)
                || !destContainer.canPlaceItem(destSlot, result, result.amount())) {
                return false;
            }
            craftCount = 1;
            addConsumeActions(grid, inputs, 1, actions);
            actions.add(new ItemStackRequestAction.PlaceAction(result.amount(), output,
                slot(destContainer, destSlot, destItem.netIdOrZero())));
            final BedrockItem combined = destItem.isEmpty() ? result.copy() : destItem.copy();
            if (!destItem.isEmpty()) {
                combined.setAmount(destItem.amount() + result.amount());
            }
            destContainer.setItem(destSlot, combined);
        } else {
            final int maxOutputCapacity = availableSpace(playerInventory, result, maxStackSize);
            craftCount = Math.min(maxCraftsByInputs, Math.min(maxOutputCapacity / result.amount(), Math.max(1, maxStackSize / result.amount())));
            if (craftCount <= 0) {
                return false;
            }
            addConsumeActions(grid, inputs, craftCount, actions);
            int remainingOutput = craftCount * result.amount();
            for (boolean mergePass : new boolean[] {true, false}) {
                for (int slotIndex = 0; slotIndex < playerInventory.size() && remainingOutput > 0; slotIndex++) {
                    final BedrockItem current = playerInventory.getItem(slotIndex);
                    if (mergePass) {
                        if (current.isEmpty() || current.isDifferent(result) || current.amount() >= maxStackSize) {
                            continue;
                        }
                    } else if (!current.isEmpty()) {
                        continue;
                    }
                    final int move = Math.min(remainingOutput, maxStackSize - current.amount());
                    if (move <= 0) {
                        continue;
                    }
                    actions.add(new ItemStackRequestAction.PlaceAction(move, output,
                        slot(playerInventory, slotIndex, current.netIdOrZero())));
                    final BedrockItem updated = current.isEmpty() ? result.copy() : current.copy();
                    updated.setAmount(current.amount() + move);
                    playerInventory.setItem(slotIndex, updated);
                    remainingOutput -= move;
                }
            }
            if (remainingOutput > 0) {
                playerInventory.setItems(previousPlayerInventory.getItems());
                return false;
            }
        }

        actions.add(0, new ItemStackRequestAction.CraftRecipeAction(recipe.networkId(), craftCount));
        actions.add(1, new ItemStackRequestAction.CraftResultsDeprecatedAction(
            List.of(new ItemStackRequestAction.CraftResultItem(resultIdentifier, result.copy())), craftCount));
        final ItemStackRequestInfo request = new ItemStackRequestInfo(requestId, actions, List.of(), TextProcessingEventOrigin.unknown);
        for (int javaSlot = 1; javaSlot <= inputs; javaSlot++) {
            final int slot = grid.bedrockSlot(javaSlot);
            final BedrockItem before = grid.getItem(slot);
            if (!before.isEmpty()) {
                grid.setItem(slot, grid.itemAfterRemovingAmount(before, craftCount));
            }
        }
        refreshPreview(user, grid);
        requests.addRequest(new InventoryRequestStorage(request, revision, previousCursor, previousContainers));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(user, new ItemStackRequestInfo[] {request});
        if (requests.hasQueuedClicks()) {
            sendPreviewSlot(user, grid);
        } else {
            inventory.resyncJavaInventory();
        }
        return true;
    }

    public static boolean placeRecipe(final UserConnection user, final Container grid, final int gridSize,
                                      final int javaContainerId, final CraftingDataStorage recipeEntry, final boolean useMaxItems) {
        if (recipeEntry == null || recipeEntry.recipe() == null
            || !"crafting_table".equals(recipeEntry.recipe().getRecipeTag())
            || !user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            return false;
        }
        final ItemDescriptor[] targetDescriptors = buildTargetGrid(recipeEntry, gridSize);
        if (targetDescriptors == null) {
            return false;
        }

        final InventoryTracker inventory = user.get(InventoryTracker.class);
        final Container playerInventory = inventory.getInventoryContainer();
        final Container cursor = inventory.getHudContainer();
        final Container previousGrid = grid.copy();
        final Container previousInventory = playerInventory.copy();
        final Container previousCursor = cursor.copy();
        final ItemRewriter itemRewriter = user.get(ItemRewriter.class);

        final InventoryRequestTracker requests = user.get(InventoryRequestTracker.class);
        final int requestId = requests.nextRequestId();
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final int inputs = gridSize * gridSize;
        final boolean[] invCreatedInRequest = new boolean[playerInventory.size()];

        // Clear any existing items in the crafting grid back to the player inventory first.
        for (int javaSlot = 1; javaSlot <= inputs; javaSlot++) {
            final int bedrockSlot = grid.bedrockSlot(javaSlot);
            BedrockItem existing = grid.getItem(bedrockSlot);
            if (existing.isEmpty()) {
                continue;
            }
            if (!grid.canTakeItem(bedrockSlot, existing.amount())) {
                restoreContainers(grid, previousGrid, playerInventory, previousInventory);
                sendGhostRecipe(user, javaContainerId, recipeEntry);
                return false;
            }
            final int maxStack = itemRewriter.maxStackSize(existing);
            for (boolean mergePass : new boolean[] {true, false}) {
                for (int invSlot = 0; invSlot < playerInventory.size() && !existing.isEmpty(); invSlot++) {
                    final BedrockItem dest = playerInventory.getItem(invSlot);
                    if (mergePass) {
                        if (dest.isEmpty() || dest.isDifferent(existing) || dest.amount() >= maxStack) {
                            continue;
                        }
                    } else if (!dest.isEmpty()) {
                        continue;
                    }
                    final int count = Math.min(existing.amount(), maxStack - dest.amount());
                    if (count <= 0 || !playerInventory.canPlaceItem(invSlot, existing, count)) {
                        continue;
                    }
                    final int destNetId = dest.isEmpty() ? 0 : (invCreatedInRequest[invSlot] ? requestId : dest.netIdOrZero());
                    actions.add(new ItemStackRequestAction.PlaceAction(count,
                        slot(grid, bedrockSlot, existing.netIdOrZero()),
                        slot(playerInventory, invSlot, destNetId)));
                    if (dest.isEmpty()) {
                        invCreatedInRequest[invSlot] = true;
                    }
                    final BedrockItem moved = dest.isEmpty() ? existing.copy() : dest.copy();
                    moved.setAmount(dest.amount() + count);
                    playerInventory.setItem(invSlot, moved);
                    existing = grid.itemAfterRemovingAmount(existing, count);
                    grid.setItem(bedrockSlot, existing);
                }
            }
            if (!existing.isEmpty()) {
                restoreContainers(grid, previousGrid, playerInventory, previousInventory);
                sendGhostRecipe(user, javaContainerId, recipeEntry);
                return false;
            }
        }

        // Plan rounds and coalesce placements per (gridSlot, invSlot) so multi-item requests use valid stack network IDs.
        final int maxRounds = useMaxItems ? 64 : 1;
        final int[] remainingInInv = new int[playerInventory.size()];
        for (int invSlot = 0; invSlot < playerInventory.size(); invSlot++) {
            remainingInInv[invSlot] = playerInventory.getItem(invSlot).amount();
        }
        final BedrockItem[] plannedGridItem = BedrockItem.emptyArray(inputs);
        final int[] plannedGridAmount = new int[inputs];
        final int[][] plannedCounts = new int[inputs][playerInventory.size()];
        int placedRounds = 0;
        for (int round = 0; round < maxRounds; round++) {
            final int[] chosenInvSlots = new int[inputs];
            final int[] roundTake = new int[playerInventory.size()];
            boolean completeRound = true;
            for (int i = 0; i < inputs; i++) {
                chosenInvSlots[i] = -1;
                final ItemDescriptor descriptor = targetDescriptors[i];
                if (descriptor == null || descriptor.getType() == ItemDescriptorType.INVALID) {
                    continue;
                }
                final BedrockItem existingInSlot = plannedGridItem[i];
                int foundSlot = -1;
                for (int invSlot = 0; invSlot < playerInventory.size(); invSlot++) {
                    final BedrockItem candidate = playerInventory.getItem(invSlot);
                    if (candidate.isEmpty() || remainingInInv[invSlot] - roundTake[invSlot] <= 0
                        || !playerInventory.canTakeItem(invSlot, 1)) {
                        continue;
                    }
                    if (!descriptor.matchesItem(user, candidate)) {
                        continue;
                    }
                    if (!existingInSlot.isEmpty()
                        && (existingInSlot.isDifferent(candidate) || plannedGridAmount[i] >= itemRewriter.maxStackSize(existingInSlot))) {
                        continue;
                    }
                    foundSlot = invSlot;
                    break;
                }
                if (foundSlot == -1) {
                    completeRound = false;
                    break;
                }
                chosenInvSlots[i] = foundSlot;
                roundTake[foundSlot]++;
            }
            if (!completeRound) {
                break;
            }
            for (int i = 0; i < inputs; i++) {
                final int invSlot = chosenInvSlots[i];
                if (invSlot == -1) {
                    continue;
                }
                if (plannedGridItem[i].isEmpty()) {
                    plannedGridItem[i] = playerInventory.getItem(invSlot);
                }
                plannedGridAmount[i]++;
                plannedCounts[i][invSlot]++;
                remainingInInv[invSlot]--;
            }
            placedRounds++;
        }

        if (placedRounds == 0) {
            restoreContainers(grid, previousGrid, playerInventory, previousInventory);
            sendGhostRecipe(user, javaContainerId, recipeEntry);
            return false;
        }

        for (int i = 0; i < inputs; i++) {
            final int bedrockGridSlot = grid.bedrockSlot(i + 1);
            boolean gridCreatedInRequest = false;
            for (int invSlot = 0; invSlot < playerInventory.size(); invSlot++) {
                final int count = plannedCounts[i][invSlot];
                if (count <= 0) {
                    continue;
                }
                final BedrockItem sourceItem = playerInventory.getItem(invSlot);
                final BedrockItem destItem = grid.getItem(bedrockGridSlot);
                final int sourceNetId = invCreatedInRequest[invSlot] ? requestId : sourceItem.netIdOrZero();
                final int destNetId = destItem.isEmpty() ? 0 : (gridCreatedInRequest ? requestId : destItem.netIdOrZero());
                actions.add(new ItemStackRequestAction.PlaceAction(count,
                    slot(playerInventory, invSlot, sourceNetId),
                    slot(grid, bedrockGridSlot, destNetId)));
                if (destItem.isEmpty()) {
                    gridCreatedInRequest = true;
                }
                final BedrockItem updatedDest = destItem.isEmpty() ? sourceItem.copy() : destItem.copy();
                updatedDest.setAmount(destItem.amount() + count);
                grid.setItem(bedrockGridSlot, updatedDest);
                playerInventory.setItem(invSlot, playerInventory.itemAfterRemovingAmount(sourceItem, count));
            }
        }

        final ItemStackRequestInfo request = new ItemStackRequestInfo(requestId, actions, List.of(), TextProcessingEventOrigin.unknown);
        refreshPreview(user, grid);
        requests.addRequest(new InventoryRequestStorage(request, 0, previousCursor, List.of(previousGrid, previousInventory)));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(user, new ItemStackRequestInfo[] {request});
        if (requests.hasQueuedClicks()) {
            sendPreviewSlot(user, grid);
        } else {
            inventory.resyncJavaInventory();
        }
        return true;
    }

    private static ItemDescriptor[] buildTargetGrid(final CraftingDataStorage recipeEntry, final int gridSize) {
        final int inputs = gridSize * gridSize;
        final ItemDescriptor[] target = new ItemDescriptor[inputs];
        if (recipeEntry.recipe() instanceof ShapedRecipe shaped) {
            final ItemDescriptor[][] pattern = shaped.getPattern();
            if (pattern.length == 0 || pattern.length > gridSize || pattern[0].length > gridSize) {
                return null;
            }
            for (int y = 0; y < pattern.length; y++) {
                for (int x = 0; x < pattern[y].length; x++) {
                    target[y * gridSize + x] = pattern[y][x];
                }
            }
            return target;
        }
        if (recipeEntry.recipe() instanceof ShapelessRecipe shapeless) {
            final List<ItemDescriptor> ingredients = shapeless.getIngredients();
            if (ingredients.size() > inputs) {
                return null;
            }
            for (int i = 0; i < ingredients.size(); i++) {
                target[i] = ingredients.get(i);
            }
            return target;
        }
        return null;
    }

    private static void restoreContainers(final Container grid, final Container previousGrid,
                                          final Container playerInventory, final Container previousInventory) {
        grid.setItems(previousGrid.getItems());
        playerInventory.setItems(previousInventory.getItems());
    }

    private static void sendGhostRecipe(final UserConnection user, final int javaContainerId, final CraftingDataStorage recipeEntry) {
        if (recipeEntry.recipe() == null || !recipeEntry.recipe().isRecipeBookDisplayable()) {
            return;
        }
        final PacketWrapper ghost = PacketWrapper.create(ClientboundPackets26_3.PLACE_GHOST_RECIPE, user);
        ghost.write(Types.VAR_INT, javaContainerId);
        recipeEntry.recipe().writeJavaRecipeData(ghost, user);
        ghost.send(BedrockProtocol.class);
    }

    private static int maxCraftsFromGrid(final Container grid, final int inputs) {
        int maxCrafts = Integer.MAX_VALUE;
        for (int javaSlot = 1; javaSlot <= inputs; javaSlot++) {
            final BedrockItem item = grid.getItem(grid.bedrockSlot(javaSlot));
            if (!item.isEmpty()) {
                maxCrafts = Math.min(maxCrafts, item.amount());
            }
        }
        return maxCrafts == Integer.MAX_VALUE ? 0 : maxCrafts;
    }

    private static void addConsumeActions(final Container grid, final int inputs, final int count,
                                          final List<ItemStackRequestAction> actions) {
        for (int javaSlot = 1; javaSlot <= inputs; javaSlot++) {
            final int slot = grid.bedrockSlot(javaSlot);
            final BedrockItem item = grid.getItem(slot);
            if (!item.isEmpty()) {
                actions.add(new ItemStackRequestAction.ConsumeAction(count, slot(grid, slot, item.netIdOrZero())));
            }
        }
    }

    private static int availableSpace(final Container inventory, final BedrockItem result, final int maxStackSize) {
        int space = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            final BedrockItem current = inventory.getItem(slot);
            if (current.isEmpty()) {
                space += maxStackSize;
            } else if (!current.isDifferent(result) && current.amount() < maxStackSize) {
                space += maxStackSize - current.amount();
            }
        }
        return space;
    }

    private static boolean canFit(final BedrockItem current, final BedrockItem result, final int maxStackSize) {
        return (current.isEmpty() || !current.isDifferent(result)) && current.amount() + result.amount() <= maxStackSize;
    }

    private static BedrockItem result(final CraftingDataStorage recipe) {
        if (recipe != null) {
            if (recipe.recipe() instanceof ShapedRecipe shaped && !shaped.getResults().isEmpty()) {
                return shaped.getResults().get(0);
            }
            if (recipe.recipe() instanceof ShapelessRecipe shapeless && !shapeless.getResults().isEmpty()) {
                return shapeless.getResults().get(0);
            }
        }
        return BedrockItem.empty();
    }

    private static ItemStackRequestSlotInfo slot(final Container container, final int slot, final int stackId) {
        return new ItemStackRequestSlotInfo(container.getFullContainerName(slot), (byte) slot, stackId);
    }

    private CraftingGrid() {
    }

}
