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
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;

import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;

import java.util.ArrayList;
import java.util.List;

public abstract class InputContainer extends Container {

    private boolean closing;
    private Integer closingRequestId;

    protected InputContainer(final UserConnection user, final byte containerId, final ContainerType type,
                             final TextComponent title, final BlockPosition position, final int size,
                             final String... validBlockTags) {
        super(user, containerId, type, title, position, size, validBlockTags);
    }

    protected abstract int[] inputSlots();

    @Override
    public void onRequestResponse(final int requestId, final boolean accepted) {
        this.handleResponse(requestId, accepted);
    }

    public boolean handleResponse(final int requestId, final boolean success) {
        if (this.closingRequestId != null && this.closingRequestId == requestId) {
            this.closingRequestId = null;
            this.user.get(InventoryRequestTracker.class).queueClick(this::handleClose);
            return false;
        }
        return false;
    }

    @Override
    public void beginClose() {
        if (this.closing && (this.closingRequestId != null
                || this.user.get(InventoryTracker.class).getCurrentContainer() != this)) {
            return;
        }
        this.closing = true;
        this.user.get(InventoryRequestTracker.class).queueClick(this::handleClose);
    }

    public boolean handleClose() {
        final InventoryTracker inventory = this.user.get(InventoryTracker.class);
        if (!this.user.get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
            inventory.markPendingClose(this);
            PacketFactory.sendBedrockContainerClose(this.user, this.containerId, ContainerType.NONE);
            return true;
        }
        final Container player = inventory.getInventoryContainer();
        final int[] inputs = this.inputSlots();
        for (int index = 0; index <= inputs.length; index++) {
            final Container source = index == inputs.length ? inventory.getHudContainer() : this;
            final int slot = index == inputs.length ? 0 : inputs[index];
            final BedrockItem item = source.getItem(slot);
            if (item.isEmpty() || item.netId() == null) {
                continue;
            }
            final InventoryPlacement.ReturnedInput returned = InventoryPlacement.returnInput(
                    item, player.getItems(), this.user.get(ItemRewriter.class)::maxStackSize, true);
            if (returned == null) {
                continue;
            }
            final List<ItemStackRequestAction> actions = new ArrayList<>();
            for (InventoryPlacement.ReturnTransfer transfer : returned.transfers()) {
                final BedrockItem destination = player.getItem(transfer.destination());
                actions.add(new ItemStackRequestAction.PlaceAction(
                        transfer.amount(),
                        source.requestSlotInfo(slot, item.netId()),
                        player.requestSlotInfo(transfer.destination(), destination.netIdOrZero())
                ));
            }
            if (returned.dropped() > 0) {
                actions.add(new ItemStackRequestAction.DropAction(
                        returned.dropped(),
                        source.requestSlotInfo(slot, item.netId()),
                        false
                ));
            }
            if (!actions.isEmpty()) {
                final InventoryRequestTracker requests = this.user.get(InventoryRequestTracker.class);
                final ItemStackRequestInfo request = new ItemStackRequestInfo(
                        requests.nextRequestId(), actions, List.of(), TextProcessingEventOrigin.unknown);
                requests.addRequest(new InventoryRequestStorage(
                        request, 0, inventory.getHudContainer().copy(), List.of(this.copy(), player.copy())));
                this.closingRequestId = request.requestId();
                player.setItems(returned.inventory());
                source.setItem(slot, BedrockItem.empty());
                PlayerActionPacketFactory.sendBedrockInventoryRequest(this.user, new ItemStackRequestInfo[] {request});
                return true;
            }
        }
        inventory.markPendingClose(this);
        PacketFactory.sendBedrockContainerClose(this.user, this.containerId, ContainerType.NONE);
        return true;
    }

    @Override
    public boolean isClosing() {
        return this.closing;
    }

}
