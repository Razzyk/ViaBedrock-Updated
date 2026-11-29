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
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestSlotInfo;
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

    public static boolean take(final UserConnection user, final Container grid, final int inputs,
                               final int revision, final ContainerInput action) {
        if ((action != ContainerInput.PICKUP && action != ContainerInput.QUICK_MOVE)
            || !user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            return false;
        }
        final CraftingDataTracker recipes = user.get(CraftingDataTracker.class);
        final CraftingDataStorage recipe = recipes.getRecipeData(grid, "crafting_table");
        final BedrockItem result = result(recipe);
        if (result.isEmpty()) {
            return false;
        }

        final InventoryTracker inventory = user.get(InventoryTracker.class);
        final Container cursor = inventory.getHudContainer();
        final Container destination = action == ContainerInput.QUICK_MOVE ? inventory.getInventoryContainer() : cursor;
        final int maxStackSize = user.get(ItemRewriter.class).maxStackSize(result);
        final int destinationSlot = destination == cursor ? 0 : findDestination(destination, result, maxStackSize);
        if (destinationSlot < 0) {
            return false;
        }
        final BedrockItem previousDestination = destination.getItem(destinationSlot);
        if (!canFit(previousDestination, result, maxStackSize)) {
            return false;
        }

        final Container previousCursor = cursor.copy();
        final List<Container> previousContainers = destination == cursor ? List.of(grid.copy()) : List.of(grid.copy(), destination.copy());
        final InventoryRequestTracker requests = user.get(InventoryRequestTracker.class);
        final int requestId = requests.nextRequestId();
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        actions.add(new ItemStackRequestAction.CraftRecipeAction(recipe.networkId(), 1));
        for (int javaSlot = 1; javaSlot <= inputs; javaSlot++) {
            final int slot = grid.bedrockSlot(javaSlot);
            final BedrockItem item = grid.getItem(slot);
            if (!item.isEmpty()) {
                if (item.netId() == null) {
                    return false;
                }
                actions.add(new ItemStackRequestAction.ConsumeAction(1, slot(grid, slot, item.netId())));
            }
        }

        final ItemStackRequestSlotInfo output = new ItemStackRequestSlotInfo(
            new FullContainerName(ContainerEnumName.CreatedOutputContainer, null), (byte) grid.bedrockSlot(0), requestId);
        actions.add(new ItemStackRequestAction.TakeAction(result.amount(), output,
            slot(destination, destinationSlot, previousDestination.netIdOrZero())));
        final ItemStackRequestInfo request = new ItemStackRequestInfo(requestId, actions, List.of(), TextProcessingEventOrigin.unknown);

        final BedrockItem combined = previousDestination.isEmpty() ? result.copy() : previousDestination.copy();
        if (!previousDestination.isEmpty()) {
            combined.setAmount(previousDestination.amount() + result.amount());
        }
        destination.setItem(destinationSlot, combined);
        for (int javaSlot = 1; javaSlot <= inputs; javaSlot++) {
            final int slot = grid.bedrockSlot(javaSlot);
            final BedrockItem before = grid.getItem(slot);
            if (!before.isEmpty()) {
                grid.setItem(slot, grid.itemAfterRemovingAmount(before, 1));
            }
        }
        refreshPreview(user, grid);
        requests.addRequest(new InventoryRequestStorage(request, revision, previousCursor, previousContainers));
        PlayerActionPacketFactory.sendBedrockInventoryRequest(user, new ItemStackRequestInfo[] {request});
        inventory.resyncJavaInventory();
        return true;
    }

    private static int findDestination(final Container inventory, final BedrockItem result, final int maxStackSize) {
        int firstEmpty = -1;
        for (int slot = 0; slot < inventory.size(); slot++) {
            final BedrockItem current = inventory.getItem(slot);
            if (current.isEmpty()) {
                if (firstEmpty == -1) {
                    firstEmpty = slot;
                }
            } else if (canFit(current, result, maxStackSize)) {
                return slot;
            }
        }
        return firstEmpty;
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
