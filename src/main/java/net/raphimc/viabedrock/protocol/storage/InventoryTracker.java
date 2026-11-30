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
package net.raphimc.viabedrock.protocol.storage;

import com.viaversion.viaversion.api.connection.StoredObject;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.libs.fastutil.ints.IntObjectPair;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import io.netty.channel.Channel;
import io.netty.util.concurrent.ScheduledFuture;
import net.lenni0451.mcstructs_bedrock.forms.Form;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.model.container.ChestContainer;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.api.model.container.InputContainer;
import net.raphimc.viabedrock.api.model.container.InventoryPlacement;
import net.raphimc.viabedrock.api.model.container.block.CrafterContainer;
import net.raphimc.viabedrock.api.model.container.block.HopperContainer;
import net.raphimc.viabedrock.api.model.container.dynamic.BundleContainer;
import net.raphimc.viabedrock.api.model.container.entity.MerchantContainer;
import net.raphimc.viabedrock.api.model.container.player.ArmorContainer;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.model.container.player.HudContainer;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.api.model.container.player.OffhandContainer;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.PlayerActionPacketFactory;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerID;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.InteractPacketPayload_Action;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ModalFormCancelReason;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.TextProcessingEventOrigin;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomItemTags;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestInfo;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public class InventoryTracker extends StoredObject {

    private static final long PENDING_CLOSE_TIMEOUT_MS = 1000L;
    private static final long PENDING_INVENTORY_OPEN_FALLBACK_MS = 250L;
    private static final int MAX_PENDING_INVENTORY_ACTIONS = 32;

    private final InventoryContainer inventoryContainer = new InventoryContainer(this.user());
    private final OffhandContainer offhandContainer = new OffhandContainer(this.user());
    private final ArmorContainer armorContainer = new ArmorContainer(this.user());
    private final HudContainer hudContainer = new HudContainer(this.user());
    private final Map<FullContainerName, BundleContainer> dynamicContainerRegistry = new HashMap<>();
    private final Queue<Runnable> pendingInventoryActions = new ArrayDeque<>();

    private Container currentContainer = null;
    private List<CreativeStack> creativeStacks = List.of();
    private Container pendingCloseContainer = null;
    private long pendingCloseSinceMillis = 0L;
    private IntObjectPair<Form> currentForm = null;
    private boolean localInventoryOpen = false;
    private boolean pendingInventoryOpen = false;
    private boolean closeInventoryAfterOpen = false;
    private int ignoredInventoryCloses = 0;
    private long ignoredInventoryCloseExpiresMillis = 0L;
    private ScheduledFuture<?> pendingInventoryOpenFallback = null;

    public InventoryTracker(final UserConnection user) {
        super(user);
    }

    public Container getContainerClientbound(final byte containerId, final FullContainerName containerName, final BedrockItem storageItem) {
        if (containerId == this.inventoryContainer.containerId()) {
            return this.inventoryContainer;
        }
        if (containerId == this.offhandContainer.containerId()) {
            return this.offhandContainer;
        }
        if (containerId == this.armorContainer.containerId()) {
            return this.armorContainer;
        }
        if (containerId == this.hudContainer.containerId()) {
            return this.hudContainer;
        }
        if (containerId == ContainerID.CONTAINER_ID_REGISTRY.getValue() && containerName != null
            && containerName.name() == ContainerEnumName.DynamicContainer) {
            if (storageItem != null) {
                final String itemTag = BedrockProtocol.MAPPINGS.getBedrockCustomItemTags().get(this.user().get(ItemRewriter.class).getItems().inverse().get(storageItem.identifier()));
                if (!storageItem.isEmpty() && CustomItemTags.BUNDLE.equals(itemTag)) {
                    return this.dynamicContainerRegistry.computeIfAbsent(containerName, cn -> new BundleContainer(this.user(), cn));
                }
                return null;
            }
            return this.dynamicContainerRegistry.get(containerName);
        }
        if (this.currentContainer != null && containerId == this.currentContainer.containerId()) {
            return this.currentContainer;
        }
        return null;
    }

    public Container getContainerServerbound(final byte containerId) {
        if (this.currentContainer != null && containerId == this.currentContainer.javaContainerId()) {
            return this.currentContainer;
        }
        return null;
    }

    public Container getContainerFromName(final FullContainerName containerName, final int slot) {
        if (containerName.name() == ContainerEnumName.InventoryContainer
            || containerName.name() == ContainerEnumName.HotbarContainer
            || containerName.name() == ContainerEnumName.CombinedHotbarAndInventoryContainer) {
            return this.inventoryContainer;
        }
        if (containerName.name() == ContainerEnumName.OffhandContainer) {
            return this.offhandContainer;
        }
        if (containerName.name() == ContainerEnumName.ArmorContainer) {
            return this.armorContainer;
        }
        if (containerName.name() == ContainerEnumName.CursorContainer) {
            return this.hudContainer;
        }
        if (containerName.name() == ContainerEnumName.DynamicContainer) {
            return this.dynamicContainerRegistry.get(containerName);
        }
        if (this.currentContainer != null && this.currentContainer.hasBedrockSlot(slot)
            && this.matchesCurrentContainerName(containerName, slot)) {
            return this.currentContainer;
        }
        if (containerName.name() == ContainerEnumName.CraftingInputContainer
            || containerName.name() == ContainerEnumName.CraftingOutputPreviewContainer
            || containerName.name() == ContainerEnumName.CreatedOutputContainer) {
            return this.hudContainer;
        }
        return null;
    }

    private boolean matchesCurrentContainerName(final FullContainerName containerName, final int slot) {
        if (containerName.equals(this.currentContainer.getFullContainerName(slot))) {
            return true;
        }
        final ContainerEnumName name = containerName.name();
        if (this.currentContainer instanceof ChestContainer) {
            return name == ContainerEnumName.LevelEntityContainer
                || name == ContainerEnumName.BarrelContainer
                || name == ContainerEnumName.ShulkerBoxContainer;
        }
        if (this.currentContainer instanceof CrafterContainer) {
            return name == ContainerEnumName.CrafterLevelEntityContainer
                || name == ContainerEnumName.AnvilInputContainer;
        }
        if (this.currentContainer.type() == ContainerType.HORSE) {
            return name == ContainerEnumName.HorseEquipContainer
                || name == ContainerEnumName.LevelEntityContainer;
        }
        if (slot == 50) {
            return switch (this.currentContainer.type()) {
                case WORKBENCH -> name == ContainerEnumName.CraftingOutputPreviewContainer;
                case ANVIL -> name == ContainerEnumName.AnvilResultPreviewContainer;
                case GRINDSTONE -> name == ContainerEnumName.GrindstoneResultPreviewContainer;
                case SMITHING_TABLE -> name == ContainerEnumName.SmithingTableResultPreviewContainer;
                case STONECUTTER -> name == ContainerEnumName.StonecutterResultPreviewContainer;
                case LOOM -> name == ContainerEnumName.LoomResultPreviewContainer;
                case CARTOGRAPHY -> name == ContainerEnumName.CartographyResultPreviewContainer;
                case TRADE -> name == ContainerEnumName.TradeResultPreviewContainer
                    || name == ContainerEnumName.Trade2ResultPreviewContainer;
                default -> false;
            };
        }
        return false;
    }

    public Container getHudSlotContainer(final int slot) {
        if (this.currentContainer != null && this.currentContainer.hasBedrockSlot(slot)) {
            switch (this.currentContainer.type()) {
                case WORKBENCH, ANVIL, BEACON, ENCHANTMENT, GRINDSTONE, SMITHING_TABLE, STONECUTTER, LOOM, CARTOGRAPHY, TRADE -> {
                    return this.currentContainer;
                }
                default -> {
                }
            }
        }
        return this.hudContainer;
    }

    public BundleContainer getDynamicContainer(final FullContainerName containerName) {
        return this.dynamicContainerRegistry.get(containerName);
    }

    public void removeDynamicContainer(final FullContainerName containerName) {
        this.dynamicContainerRegistry.remove(containerName);
    }

    public boolean requestInventoryOpenAndQueue(final Runnable action) {
        if (this.currentContainer instanceof InventoryContainer) {
            this.user().get(InventoryRequestTracker.class).queueClick(action);
            return true;
        }
        if (this.currentContainer != null) {
            return false;
        }
        if (this.pendingCloseContainer instanceof InventoryContainer) {
            this.ignoredInventoryCloses++;
            this.ignoredInventoryCloseExpiresMillis = System.currentTimeMillis() + PENDING_CLOSE_TIMEOUT_MS;
            this.pendingCloseContainer = null;
            this.pendingCloseSinceMillis = 0L;
        }
        this.closeInventoryAfterOpen = false;
        if (this.pendingInventoryActions.size() < MAX_PENDING_INVENTORY_ACTIONS) {
            this.pendingInventoryActions.add(action);
        }
        if (!this.pendingInventoryOpen) {
            this.pendingInventoryOpen = true;
            final EntityTracker entityTracker = this.user().get(EntityTracker.class);
            if (entityTracker != null && entityTracker.getClientPlayer() != null) {
                final PacketWrapper interact = PacketWrapper.create(ServerboundBedrockPackets.INTERACT, this.user());
                interact.write(Types.UNSIGNED_BYTE, (short) InteractPacketPayload_Action.OpenInventory.getValue()); // action
                interact.write(BedrockTypes.UNSIGNED_VAR_LONG, entityTracker.getClientPlayer().runtimeId()); // target entity runtime id
                interact.write(BedrockTypes.OPTIONAL_POSITION_3F, null); // position
                interact.sendToServer(BedrockProtocol.class);
            }
            this.scheduleInventoryOpenFallback();
        }
        return true;
    }

    public void openInventoryContainer(final byte containerId, final BlockPosition position) {
        this.cancelInventoryOpenFallback();
        this.pendingInventoryOpen = false;
        this.pendingCloseContainer = null;
        this.pendingCloseSinceMillis = 0L;
        if (this.currentContainer != null) {
            this.currentContainer.cancelDrag();
        }
        this.localInventoryOpen = false;
        final InventoryContainer opened = new InventoryContainer(this.user(), containerId, position, this.inventoryContainer);
        this.currentContainer = opened;
        this.flushPendingInventoryActions();
        if (this.closeInventoryAfterOpen) {
            this.closeInventoryAfterOpen = false;
            this.user().get(InventoryRequestTracker.class).queueClick(() -> {
                if (this.currentContainer == opened) {
                    PacketFactory.sendBedrockContainerClose(this.user(), opened.containerId(), ContainerType.NONE);
                    this.markPendingClose(opened);
                }
            });
        }
    }

    public void openLocalInventory() {
        this.cancelInventoryOpenFallback();
        this.pendingInventoryOpen = false;
        if (this.currentContainer != null) {
            return;
        }
        this.currentContainer = this.inventoryContainer;
        this.localInventoryOpen = true;
        this.flushPendingInventoryActions();
        if (this.closeInventoryAfterOpen) {
            this.closeInventoryAfterOpen = false;
            this.user().get(InventoryRequestTracker.class).queueClick(() -> {
                if (this.localInventoryOpen && this.currentContainer == this.inventoryContainer) {
                    this.closeLocalInventory();
                }
            });
        }
    }

    public void openContainer(final Container container) {
        this.cancelInventoryOpenFallback();
        this.pendingInventoryOpen = false;
        this.closeInventoryAfterOpen = false;
        this.pendingInventoryActions.clear();
        if (!(this.pendingCloseContainer instanceof ChestContainer chest) || chest.ownerId() == -1L) {
            this.pendingCloseContainer = null;
            this.pendingCloseSinceMillis = 0L;
        }
        if (this.currentForm != null) {
            this.closeCurrentForm();
        }
        if (this.currentContainer != null) {
            this.currentContainer.cancelDrag();
            if (this.currentContainer instanceof InventoryContainer) {
                this.hudContainer.clearCraftingSlots();
            } else {
                this.hudContainer.setItem(0, BedrockItem.empty());
                this.resyncJavaCursor();
            }
            final InventoryRequestTracker requestTracker = this.user().get(InventoryRequestTracker.class);
            if (requestTracker != null) {
                requestTracker.onServerContainerClosed(this.currentContainer);
            }
        }
        this.localInventoryOpen = false;
        this.currentContainer = container;
    }

    public void onContainerActorRemoved(final long ownerId) {
        if (this.currentContainer instanceof ChestContainer chest && chest.ownerId() == ownerId && ownerId != -1L) {
            PacketFactory.sendJavaContainerClose(this.user(), Byte.toUnsignedInt(chest.javaContainerId()));
            this.markPendingClose(chest);
            PacketFactory.sendBedrockContainerClose(this.user(), chest.containerId(), ContainerType.NONE);
        }
    }

    public Byte handleClientContainerClose(final byte javaContainerId) {
        if (javaContainerId == ContainerID.CONTAINER_ID_INVENTORY.getValue()) {
            if (this.pendingInventoryOpen && this.currentContainer == null) {
                this.closeInventoryAfterOpen = true;
                return null;
            }
            if (this.localInventoryOpen && this.currentContainer instanceof InventoryContainer) {
                this.closeLocalInventory();
                return null;
            }
        }
        final Container container = this.getContainerServerbound(javaContainerId);
        if (container == null) {
            return null;
        }
        if (container instanceof InputContainer input) {
            input.beginClose();
            return null;
        }
        this.markPendingClose(container);
        return container.containerId();
    }

    public Integer handleServerContainerClose(final byte containerId, final ContainerType containerType, final boolean serverInitiated) {
        if (!serverInitiated) {
            if (this.pendingCloseContainer != null
                && (containerId == this.pendingCloseContainer.containerId() || containerId == ContainerID.CONTAINER_ID_NONE.getValue())) {
                this.pendingCloseContainer = null;
                this.pendingCloseSinceMillis = 0L;
                if (this.currentContainer == null) {
                    this.hudContainer.setItem(0, BedrockItem.empty());
                }
                return null;
            }
            if (this.pendingCloseContainer == null && containerId == this.inventoryContainer.containerId()) {
                if (this.ignoredInventoryCloses > 0 && System.currentTimeMillis() <= this.ignoredInventoryCloseExpiresMillis) {
                    this.ignoredInventoryCloses--;
                    if (this.ignoredInventoryCloses == 0) {
                        this.ignoredInventoryCloseExpiresMillis = 0L;
                    }
                    return null;
                }
                if (this.pendingInventoryOpen && this.currentContainer == null) {
                    return null;
                }
            }
            if (this.pendingCloseContainer == null && this.currentContainer != null && !this.localInventoryOpen
                && containerId == this.currentContainer.containerId()) {
                final Container closed = this.currentContainer;
                this.setCurrentContainerClosed(false);
                return Byte.toUnsignedInt(closed.javaContainerId());
            }
            return null;
        }

        if (this.currentContainer != null && !this.localInventoryOpen
            && (containerId == this.currentContainer.containerId() || containerId == ContainerID.CONTAINER_ID_NONE.getValue())) {
            if (!this.isMatchingCloseType(this.currentContainer, containerType)) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Server tried to close container, but container type was not correct (" + containerType + " != " + this.currentContainer.type() + ")");
                return null;
            }
            final Container closed = this.currentContainer;
            this.setCurrentContainerClosed(true);
            return Byte.toUnsignedInt(closed.javaContainerId());
        }
        if (this.pendingCloseContainer != null
            && (containerId == this.pendingCloseContainer.containerId() || containerId == ContainerID.CONTAINER_ID_NONE.getValue())) {
            this.pendingCloseContainer = null;
            this.pendingCloseSinceMillis = 0L;
            if (this.currentContainer == null) {
                this.hudContainer.setItem(0, BedrockItem.empty());
            }
            return null;
        }
        return null;
    }

    private boolean isMatchingCloseType(final Container container, final ContainerType containerType) {
        if (containerType == null || containerType == ContainerType.NONE || containerType == container.type()) {
            return true;
        }
        if (container instanceof ChestContainer) {
            return containerType == ContainerType.CONTAINER
                || containerType == ContainerType.MINECART_CHEST
                || containerType == ContainerType.CHEST_BOAT;
        }
        if (container instanceof HopperContainer) {
            return containerType == ContainerType.HOPPER || containerType == ContainerType.MINECART_HOPPER;
        }
        return false;
    }

    public void markPendingClose(final Container container) {
        container.cancelDrag();
        if (container instanceof InventoryContainer) {
            this.hudContainer.clearCraftingSlots();
        } else {
            final InventoryRequestTracker requestTracker = this.user().get(InventoryRequestTracker.class);
            if (requestTracker != null) {
                requestTracker.onServerContainerClosed(container);
            }
        }
        this.hudContainer.setItem(0, BedrockItem.empty());
        if (this.currentContainer == container) {
            this.currentContainer = null;
            this.localInventoryOpen = false;
        }
        this.pendingCloseContainer = container;
        this.pendingCloseSinceMillis = System.currentTimeMillis();
    }

    public void setCurrentContainerClosed(final boolean serverInitiated) {
        this.cancelInventoryOpenFallback();
        this.pendingInventoryOpen = false;
        this.closeInventoryAfterOpen = false;
        this.pendingInventoryActions.clear();
        if (serverInitiated && this.currentContainer != null && !this.localInventoryOpen) {
            PacketFactory.sendBedrockContainerClose(this.user(), this.currentContainer.containerId(), ContainerType.NONE);
        }
        if (this.currentContainer != null) {
            this.currentContainer.cancelDrag();
            if (this.currentContainer instanceof InventoryContainer) {
                this.hudContainer.clearCraftingSlots();
            } else {
                final InventoryRequestTracker requestTracker = this.user().get(InventoryRequestTracker.class);
                if (requestTracker != null) {
                    requestTracker.onServerContainerClosed(this.currentContainer);
                }
            }
        }
        this.hudContainer.setItem(0, BedrockItem.empty());
        this.currentContainer = null;
        this.localInventoryOpen = false;
        this.pendingCloseContainer = null;
        this.pendingCloseSinceMillis = 0L;
    }

    public void closeCurrentForm() {
        if (this.currentForm == null) {
            throw new IllegalStateException("There is no form currently open");
        }
        final PacketWrapper modalFormResponse = PacketWrapper.create(ServerboundBedrockPackets.MODAL_FORM_RESPONSE, this.user());
        modalFormResponse.write(BedrockTypes.UNSIGNED_VAR_INT, this.currentForm.leftInt()); // id
        modalFormResponse.write(Types.BOOLEAN, false); // has response
        modalFormResponse.write(Types.BOOLEAN, true); // has cancel reason
        modalFormResponse.write(Types.BYTE, (byte) ModalFormCancelReason.UserClosed.getValue()); // cancel reason
        modalFormResponse.sendToServer(BedrockProtocol.class);
        this.currentForm = null;
    }

    public void tick() {
        if (this.pendingCloseContainer != null && System.currentTimeMillis() - this.pendingCloseSinceMillis >= PENDING_CLOSE_TIMEOUT_MS) {
            this.pendingCloseContainer = null;
            this.pendingCloseSinceMillis = 0L;
        }
        if (this.currentContainer instanceof InputContainer input && input.isClosing()) {
            return;
        }
        if (this.currentContainer instanceof MerchantContainer merchant) {
            final EntityTracker entities = this.user().get(EntityTracker.class);
            final Entity actor = entities != null ? entities.getEntityByUid(merchant.traderId()) : null;
            if (actor == null || (entities.getClientPlayer() != null
                    && actor.position().distanceTo(entities.getClientPlayer().position()) > 6)) {
                PacketFactory.sendJavaContainerClose(this.user(), Byte.toUnsignedInt(merchant.javaContainerId()));
                merchant.beginClose();
                return;
            }
            merchant.updateActorState(actor);
        }
    }

    public boolean isContainerOpen() {
        return this.currentContainer != null || this.pendingCloseContainer != null;
    }

    public boolean hasServerContainerOpen() {
        return (this.currentContainer != null && !this.localInventoryOpen) || this.pendingCloseContainer != null;
    }

    public boolean isLocalInventoryOpen() {
        return this.localInventoryOpen;
    }

    public boolean isPendingInventoryOpen() {
        return this.pendingInventoryOpen;
    }

    public boolean isAnyScreenOpen() {
        return this.isContainerOpen() || this.currentForm != null;
    }

    public InventoryContainer getInventoryContainer() {
        return this.inventoryContainer;
    }

    public OffhandContainer getOffhandContainer() {
        return this.offhandContainer;
    }

    public ArmorContainer getArmorContainer() {
        return this.armorContainer;
    }

    public HudContainer getHudContainer() {
        return this.hudContainer;
    }

    public Container getCurrentContainer() {
        return this.currentContainer;
    }

    public void setCreativeStacks(final List<CreativeStack> stacks) {
        this.creativeStacks = List.copyOf(stacks);
    }

    public CreativeStack findCreativeStack(final Item requested) {
        final Item single = requested.copy();
        single.setAmount(1);
        CreativeStack sameItemId = null;
        for (CreativeStack stack : this.creativeStacks) {
            if (stack.javaStack.identifier() != single.identifier()) {
                continue;
            }
            if (stack.javaStack.dataContainer().equals(single.dataContainer())) {
                return stack;
            }
            if (sameItemId == null && single.dataContainer().isEmpty()) {
                sameItemId = stack;
            }
        }
        return sameItemId;
    }

    public void resyncJavaInventory() {
        PacketFactory.sendJavaContainerSetContent(this.user(), this.inventoryContainer);
        if (this.currentContainer != null && this.currentContainer.type() != ContainerType.INVENTORY) {
            PacketFactory.sendJavaContainerSetContent(this.user(), this.currentContainer);
        }
        this.resyncJavaCursor();
    }

    public void resyncJavaCursor() {
        final PacketWrapper cursor = PacketWrapper.create(ClientboundPackets26_3.SET_CURSOR_ITEM, this.user());
        cursor.write(VersionedTypes.V26_3.item, this.hudContainer.getJavaItem(0));
        cursor.send(BedrockProtocol.class);
    }

    public void setCurrentContainer(final Container container) {
        if (this.isContainerOpen()) {
            throw new IllegalStateException("There is already another container open");
        }
        this.localInventoryOpen = false;
        this.currentContainer = container;
    }

    public void replaceCurrentContainer(final Container previous, final Container replacement) {
        if (this.currentContainer != previous || previous.containerId() != replacement.containerId()) {
            throw new IllegalStateException("Cannot replace a different container");
        }
        this.currentContainer = replacement;
    }

    public Container getPendingCloseContainer() {
        return this.pendingCloseContainer;
    }

    public IntObjectPair<Form> getCurrentForm() {
        return this.currentForm;
    }

    public void setCurrentForm(final IntObjectPair<Form> currentForm) {
        this.currentForm = currentForm;
    }

    private void closeLocalInventory() {
        if (this.currentContainer != null) {
            this.currentContainer.cancelDrag();
        }
        this.currentContainer = null;
        this.localInventoryOpen = false;
        final GameSessionStorage gameSession = this.user().get(GameSessionStorage.class);
        final InventoryRequestTracker requestTracker = this.user().get(InventoryRequestTracker.class);
        if (gameSession != null && gameSession.isInventoryServerAuthoritative()
                && requestTracker != null && this.hasTemporaryHudItems()) {
            requestTracker.queueClick(this::returnTemporaryHudItems);
            return;
        }
        this.hudContainer.setItem(0, BedrockItem.empty());
        this.hudContainer.clearCraftingSlots();
    }

    private boolean hasTemporaryHudItems() {
        if (!this.hudContainer.getItem(0).isEmpty()) {
            return true;
        }
        for (int slot = 28; slot <= 31; slot++) {
            if (!this.hudContainer.getItem(slot).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private void returnTemporaryHudItems() {
        final GameSessionStorage gameSession = this.user().get(GameSessionStorage.class);
        if (gameSession == null || !gameSession.isInventoryServerAuthoritative()) {
            this.hudContainer.setItem(0, BedrockItem.empty());
            this.hudContainer.clearCraftingSlots();
            return;
        }
        final int[] slots = new int[]{0, 28, 29, 30, 31};
        final InventoryRequestTracker requests = this.user().get(InventoryRequestTracker.class);
        final int requestId = requests.nextRequestId();
        final Container previousCursor = this.hudContainer.copy();
        final Container previousInventory = this.inventoryContainer.copy();
        final List<ItemStackRequestAction> actions = new ArrayList<>();
        final boolean[] createdInRequest = new boolean[this.inventoryContainer.size()];
        for (int slot : slots) {
            final BedrockItem item = this.hudContainer.getItem(slot);
            if (item.isEmpty()) {
                continue;
            }
            if (item.netId() == null) {
                this.hudContainer.setItem(slot, BedrockItem.empty());
                continue;
            }
            final InventoryPlacement.ReturnedInput returned = InventoryPlacement.returnInput(
                item, this.inventoryContainer.getItems(), this.user().get(ItemRewriter.class)::maxStackSize, true);
            if (returned == null) {
                continue;
            }
            for (InventoryPlacement.ReturnTransfer transfer : returned.transfers()) {
                final BedrockItem destination = this.inventoryContainer.getItem(transfer.destination());
                final int destNetId = destination.isEmpty() ? 0
                    : (createdInRequest[transfer.destination()] ? requestId : destination.netIdOrZero());
                actions.add(new ItemStackRequestAction.PlaceAction(
                    transfer.amount(),
                    this.hudContainer.requestSlotInfo(slot, item.netId()),
                    this.inventoryContainer.requestSlotInfo(transfer.destination(), destNetId)
                ));
                if (destination.isEmpty()) {
                    createdInRequest[transfer.destination()] = true;
                }
            }
            if (returned.dropped() > 0) {
                actions.add(new ItemStackRequestAction.DropAction(
                    returned.dropped(),
                    this.hudContainer.requestSlotInfo(slot, item.netId()),
                    false
                ));
            }
            this.inventoryContainer.setItems(returned.inventory());
            this.hudContainer.setItem(slot, BedrockItem.empty());
        }
        if (!actions.isEmpty()) {
            final ItemStackRequestInfo request = new ItemStackRequestInfo(
                requestId, actions, List.of(), TextProcessingEventOrigin.unknown);
            requests.addRequest(new InventoryRequestStorage(request, 0, previousCursor, List.of(previousInventory)));
            PlayerActionPacketFactory.sendBedrockInventoryRequest(this.user(), new ItemStackRequestInfo[]{request});
            this.resyncJavaInventory();
        }
        this.hudContainer.setItem(0, BedrockItem.empty());
        this.hudContainer.clearCraftingSlots();
    }

    private void flushPendingInventoryActions() {
        final InventoryRequestTracker requestTracker = this.user().get(InventoryRequestTracker.class);
        while (!this.pendingInventoryActions.isEmpty()) {
            final Runnable action = this.pendingInventoryActions.remove();
            if (requestTracker != null) {
                requestTracker.queueClick(action);
            } else {
                action.run();
            }
        }
    }

    private void scheduleInventoryOpenFallback() {
        this.cancelInventoryOpenFallback();
        final Channel channel = this.user().getChannel();
        if (channel != null && channel.eventLoop() != null) {
            this.pendingInventoryOpenFallback = channel.eventLoop().schedule(() -> {
                if (channel.isActive() && this.pendingInventoryOpen && this.currentContainer == null) {
                    this.openLocalInventory();
                }
            }, PENDING_INVENTORY_OPEN_FALLBACK_MS, TimeUnit.MILLISECONDS);
        }
    }

    private void cancelInventoryOpenFallback() {
        if (this.pendingInventoryOpenFallback != null) {
            this.pendingInventoryOpenFallback.cancel(false);
            this.pendingInventoryOpenFallback = null;
        }
    }

    public record CreativeStack(int id, BedrockItem bedrockStack, Item javaStack) {
    }

}
