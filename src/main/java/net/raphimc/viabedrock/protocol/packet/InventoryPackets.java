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
package net.raphimc.viabedrock.protocol.packet;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.StringTag;
import com.viaversion.nbt.tag.Tag;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.Holder;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandlers;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.libs.fastutil.ints.IntObjectPair;
import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonParser;
import com.viaversion.viaversion.libs.gson.JsonPrimitive;
import com.viaversion.viaversion.libs.mcstructs.converter.impl.v1_21_5.NbtConverter_v1_21_5;
import com.viaversion.viaversion.libs.mcstructs.core.Identifier;
import com.viaversion.viaversion.libs.mcstructs.dialog.ActionButton;
import com.viaversion.viaversion.libs.mcstructs.dialog.AfterAction;
import com.viaversion.viaversion.libs.mcstructs.dialog.Dialog;
import com.viaversion.viaversion.libs.mcstructs.dialog.Input;
import com.viaversion.viaversion.libs.mcstructs.dialog.action.CustomAllAction;
import com.viaversion.viaversion.libs.mcstructs.dialog.body.PlainMessageBody;
import com.viaversion.viaversion.libs.mcstructs.dialog.impl.MultiActionDialog;
import com.viaversion.viaversion.libs.mcstructs.dialog.impl.NoticeDialog;
import com.viaversion.viaversion.libs.mcstructs.dialog.input.BooleanInput;
import com.viaversion.viaversion.libs.mcstructs.dialog.input.NumberRangeInput;
import com.viaversion.viaversion.libs.mcstructs.dialog.input.SingleOptionInput;
import com.viaversion.viaversion.libs.mcstructs.dialog.input.TextInput;
import com.viaversion.viaversion.libs.mcstructs.dialog.serializer.DialogSerializer;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;
import com.viaversion.viaversion.libs.mcstructs.text.components.StringComponent;
import com.viaversion.viaversion.libs.mcstructs.text.components.TranslationComponent;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;
import net.lenni0451.mcstructs_bedrock.forms.Form;
import net.lenni0451.mcstructs_bedrock.forms.elements.*;
import net.lenni0451.mcstructs_bedrock.forms.serializer.FormSerializer;
import net.lenni0451.mcstructs_bedrock.forms.types.ActionForm;
import net.lenni0451.mcstructs_bedrock.forms.types.CustomForm;
import net.lenni0451.mcstructs_bedrock.forms.types.ModalForm;
import net.lenni0451.mcstructs_bedrock.text.utils.BedrockTextUtils;

import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.chunk.BedrockBlockEntity;
import net.raphimc.viabedrock.api.model.container.ChestContainer;
import net.raphimc.viabedrock.api.model.container.Container;
import net.raphimc.viabedrock.api.model.container.CraftingGrid;
import net.raphimc.viabedrock.api.model.container.HorseContainer;
import net.raphimc.viabedrock.api.model.container.block.*;
import net.raphimc.viabedrock.api.model.container.dynamic.BundleContainer;
import net.raphimc.viabedrock.api.model.container.player.InventoryContainer;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.util.PacketFactory;
import net.raphimc.viabedrock.api.util.TextUtil;
import net.raphimc.viabedrock.api.util.BedrockUiText;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorDataIds;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.*;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.EquipmentSlot;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomBlockTags;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.*;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;

public final class InventoryPackets {

    private static final int DIALOG_BUTTON_WIDTH = 200;

    public static void register(final BedrockProtocol protocol) {
        protocol.registerClientbound(ClientboundBedrockPackets.CONTAINER_OPEN, ClientboundPackets26_3.OPEN_SCREEN, wrapper -> {
            final ChunkTracker chunkTracker = wrapper.user().get(ChunkTracker.class);
            final BlockStateRewriter blockStateRewriter = wrapper.user().get(BlockStateRewriter.class);
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final byte containerId = wrapper.read(Types.BYTE); // container id
            final byte rawType = wrapper.read(Types.BYTE); // type
            final ContainerType type = ContainerType.getByValue(rawType);
            if (type == null) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown ContainerType: " + rawType);
                wrapper.cancel();
                return;
            }
            final BlockPosition position = wrapper.read(BedrockTypes.BLOCK_POSITION); // position
            final long entityUniqueId = wrapper.read(BedrockTypes.VAR_LONG); // entity unique id
            final EntityTracker entityTracker = wrapper.user().get(EntityTracker.class);
            final Entity containerEntity = entityUniqueId != -1L && entityTracker != null
                ? entityTracker.getEntityByUid(entityUniqueId) : null;
            final ContainerType screenType = vehicleScreenType(type, containerEntity);
            final BlockPosition containerPosition = screenType != type || entityUniqueId != -1L ? null : position;

            if (screenType == ContainerType.INVENTORY) {
                inventoryTracker.openInventoryContainer(containerId, containerPosition);
                wrapper.cancel();
                return;
            }

            final BedrockBlockEntity blockEntity = containerPosition != null && chunkTracker != null ? chunkTracker.getBlockEntity(containerPosition) : null;
            final String blockTag = containerPosition != null && chunkTracker != null && blockStateRewriter != null
                ? blockStateRewriter.tag(chunkTracker.getBlockState(containerPosition))
                : null;
            final TextComponent title = resolveContainerTitle(wrapper.user(), screenType, entityUniqueId, blockEntity, blockTag);

            if (screenType == ContainerType.HORSE) {
                openHorseContainer(wrapper, containerId, containerEntity, title, null);
                return;
            }

            final boolean doubleChest = screenType == ContainerType.CONTAINER && containerPosition != null && isPairedChest(blockEntity);
            int chestSize = doubleChest ? 54 : 27;
            if (screenType == ContainerType.CONTAINER && containerEntity != null) {
                final EntityData sizeData = containerEntity.entityData().get(ActorDataIds.CONTAINER_SIZE);
                if (sizeData != null && sizeData.value() instanceof Number actorSize) {
                    final int candidate = actorSize.intValue();
                    if (candidate >= 1 && candidate <= 54) {
                        chestSize = candidate;
                    }
                }
            }

            final Container container;
            switch (screenType) {
                case CONTAINER, MINECART_CHEST, CHEST_BOAT -> container = new ChestContainer(wrapper.user(), containerId, screenType, title, containerPosition, chestSize);
                case HOPPER, MINECART_HOPPER -> container = new HopperContainer(wrapper.user(), containerId, screenType, title, containerPosition);
                case FURNACE -> container = new FurnaceContainer(wrapper.user(), containerId, title, containerPosition);
                case BLAST_FURNACE -> container = new BlastFurnaceContainer(wrapper.user(), containerId, title, containerPosition);
                case SMOKER -> container = new SmokerContainer(wrapper.user(), containerId, title, containerPosition);
                case BREWING_STAND -> container = new BrewingStandContainer(wrapper.user(), containerId, title, containerPosition);
                case BEACON -> container = new BeaconContainer(wrapper.user(), containerId, title, containerPosition);
                case ENCHANTMENT -> container = new EnchantmentContainer(wrapper.user(), containerId, title, containerPosition);
                case ANVIL -> container = new AnvilContainer(wrapper.user(), containerId, title, containerPosition);
                case SMITHING_TABLE -> container = new SmithingContainer(wrapper.user(), containerId, title, containerPosition);
                case STONECUTTER -> container = new StonecutterContainer(wrapper.user(), containerId, title, containerPosition);
                case LOOM -> container = new LoomContainer(wrapper.user(), containerId, title, containerPosition);
                case CARTOGRAPHY -> container = new CartographyContainer(wrapper.user(), containerId, title, containerPosition);
                case LECTERN -> container = new LecternContainer(wrapper.user(), containerId, title, containerPosition, blockEntity != null ? blockEntity.tag() : null);
                case DISPENSER, DROPPER -> container = new Generic3x3Container(wrapper.user(), containerId, screenType, title, containerPosition);
                case WORKBENCH -> container = new CraftingTableContainer(wrapper.user(), containerId, title, containerPosition);
                case GRINDSTONE -> container = new GrindstoneContainer(wrapper.user(), containerId, title, containerPosition);
                case CRAFTER -> container = new CrafterContainer(wrapper.user(), containerId, title, containerPosition);
                case TRADE, COMPOUND_CREATOR, ELEMENT_CONSTRUCTOR, MATERIAL_REDUCER, LAB_TABLE -> {
                    wrapper.cancel();
                    return;
                }
                case NONE, CAULDRON, JUKEBOX, ARMOR, HAND, HUD, DECORATED_POT -> { // Bedrock client can't open these containers
                    wrapper.cancel();
                    return;
                }
                default -> {
                    wrapper.cancel();
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Tried to open unimplemented container: " + screenType);
                    PacketFactory.sendBedrockContainerClose(wrapper.user(), containerId, ContainerType.NONE);
                    return;
                }
            }
            if (container instanceof ChestContainer chest && screenType == ContainerType.CONTAINER && containerEntity != null) {
                chest.setOwnerId(entityUniqueId);
            }
            inventoryTracker.openContainer(container);

            writeOpenScreen(wrapper, container);
            if (container instanceof LecternContainer lectern) {
                lectern.sendInitialState();
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.UPDATE_EQUIP, ClientboundPackets26_3.MOUNT_SCREEN_OPEN, InventoryPackets::handleUpdateEquip);
        protocol.registerClientbound(ClientboundBedrockPackets.CONTAINER_CLOSE, ClientboundPackets26_3.CONTAINER_CLOSE, wrapper -> {
            final byte containerId = wrapper.read(Types.BYTE); // container id
            final ContainerType containerType = ContainerType.getByValue(wrapper.read(Types.BYTE)); // type
            final boolean serverInitiated = wrapper.read(Types.BOOLEAN); // server initiated

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final Integer javaContainerId = inventoryTracker.handleServerContainerClose(containerId, containerType, serverInitiated);
            if (javaContainerId == null) {
                wrapper.cancel();
                return;
            }
            wrapper.write(Types.VAR_INT, javaContainerId);
        });
        protocol.registerClientbound(ClientboundBedrockPackets.INVENTORY_CONTENT, ClientboundPackets26_3.CONTAINER_SET_CONTENT, wrapper -> {
            final ItemRewriter itemRewriter = wrapper.user().get(ItemRewriter.class);
            final int containerId = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // container id
            final BedrockItem[] items = wrapper.read(itemRewriter.newItemArrayType()); // items
            final FullContainerName containerName = wrapper.read(BedrockTypes.FULL_CONTAINER_NAME); // container name
            final BedrockItem storageItem = wrapper.read(itemRewriter.newItemType()); // storage item

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            Container container = inventoryTracker.getContainerClientbound((byte) containerId, containerName, storageItem);
            if (container instanceof ChestContainer chest && items.length != chest.size()
                && items.length >= 1 && items.length <= 54 && (chest.ownerId() != -1L || items.length % 9 == 0)) {
                // The authoritative slot count also covers servers which open a chest without sending pairing NBT or custom row counts.
                container = chest.withSize(items.length);
                inventoryTracker.replaceCurrentContainer(chest, container);
                final PacketWrapper openScreen = wrapper.create(ClientboundPackets26_3.OPEN_SCREEN);
                writeOpenScreen(openScreen, container);
                openScreen.send(BedrockProtocol.class);
            }
            if (container != null && container.setItems(items)) {
                if (container instanceof BundleContainer bundle) {
                    final Container holding = bundle.javaHoldingContainer();
                    if (holding == null) {
                        wrapper.cancel();
                        return;
                    }
                    if (holding == inventoryTracker.getHudContainer()) {
                        wrapper.setPacketType(ClientboundPackets26_3.SET_CURSOR_ITEM);
                        wrapper.write(VersionedTypes.V26_3.item, inventoryTracker.getHudContainer().getJavaItem(0));
                        return;
                    }
                }
                if (container == inventoryTracker.getHudContainer()) {
                    CraftingGrid.refreshPreview(wrapper.user(), container);
                }
                PacketFactory.writeJavaContainerSetContent(wrapper, container);
                if (container == inventoryTracker.getHudContainer()) {
                    Container updatedMenu = null;
                    for (int slot = 0; slot < items.length; slot++) {
                        final Container menu = inventoryTracker.getHudSlotContainer(slot);
                        if (menu != container && menu.setItem(slot, items[slot])) {
                            updatedMenu = menu;
                        }
                    }
                    if (updatedMenu instanceof CraftingTableContainer) {
                        CraftingGrid.refreshPreview(wrapper.user(), updatedMenu);
                    }
                    if (updatedMenu != null) {
                        PacketFactory.sendJavaContainerSetContent(wrapper.user(), updatedMenu);
                    }
                }
            } else {
                wrapper.cancel();
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.INVENTORY_SLOT, ClientboundPackets26_3.CONTAINER_SET_SLOT, wrapper -> {
            final ItemRewriter itemRewriter = wrapper.user().get(ItemRewriter.class);
            final int containerId = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // container id
            final int slot = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // slot
            final FullContainerName containerName = wrapper.read(BedrockTypes.OPTIONAL_FULL_CONTAINER_NAME); // container name
            final BedrockItem storageItem = wrapper.read(itemRewriter.optionalNewItemType()); // storage item
            final BedrockItem item = wrapper.read(itemRewriter.newItemType()); // item

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            Container container = inventoryTracker.getContainerClientbound((byte) containerId, containerName, storageItem);
            if (container == inventoryTracker.getHudContainer()) {
                container = inventoryTracker.getHudSlotContainer(slot);
            }
            if (container != null && container.setItem(slot, item)) {
                final boolean bundleOnCursor = container instanceof BundleContainer bundle
                    && bundle.javaHoldingContainer() == inventoryTracker.getHudContainer()
                    && bundle.javaSlot(slot) == 0;
                if (container instanceof BundleContainer && !bundleOnCursor && container.javaSlot(slot) < 0) {
                    wrapper.cancel();
                    return;
                }
                final boolean refreshCraftingPreview = (container == inventoryTracker.getHudContainer()
                    && ((slot >= 28 && slot <= 31) || (slot == 50 && item.isEmpty())))
                    || (container instanceof CraftingTableContainer && ((slot >= 32 && slot <= 40) || (slot == 50 && item.isEmpty())));
                if (slot == 50 && refreshCraftingPreview) {
                    CraftingGrid.refreshPreview(wrapper.user(), container);
                }
                if ((container.type() == ContainerType.HUD && slot == 0) || bundleOnCursor) { // cursor item
                    wrapper.setPacketType(ClientboundPackets26_3.SET_CURSOR_ITEM);
                } else {
                    wrapper.write(Types.VAR_INT, Byte.toUnsignedInt(container.javaContainerId())); // container id
                    wrapper.write(Types.VAR_INT, 0); // revision
                    wrapper.write(Types.SHORT, (short) container.javaSlot(slot)); // slot
                }
                wrapper.write(VersionedTypes.V26_3.item, container.getJavaItem(slot)); // item
                if (slot != 50 && refreshCraftingPreview) {
                    CraftingGrid.refreshPreview(wrapper.user(), container);
                    final PacketWrapper previewSlot = PacketWrapper.create(ClientboundPackets26_3.CONTAINER_SET_SLOT, wrapper.user());
                    previewSlot.write(Types.VAR_INT, Byte.toUnsignedInt(container.javaContainerId()));
                    previewSlot.write(Types.VAR_INT, 0);
                    previewSlot.write(Types.SHORT, (short) 0);
                    previewSlot.write(VersionedTypes.V26_3.item, container.getJavaItem(container.bedrockSlot(0)));
                    previewSlot.scheduleSend(BedrockProtocol.class);
                }
            } else {
                wrapper.cancel();
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.MODAL_FORM_REQUEST, ClientboundPackets26_3.SHOW_DIALOG, wrapper -> {
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final int id = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // id
            final String data = wrapper.read(BedrockTypes.STRING); // data

            if ((inventoryTracker.getCurrentContainer() != null && !inventoryTracker.isLocalInventoryOpen()) || inventoryTracker.getCurrentForm() != null) {
                final PacketWrapper modalFormResponse = PacketWrapper.create(ServerboundBedrockPackets.MODAL_FORM_RESPONSE, wrapper.user());
                modalFormResponse.write(BedrockTypes.UNSIGNED_VAR_INT, id); // id
                modalFormResponse.write(Types.BOOLEAN, false); // has response
                modalFormResponse.write(Types.BOOLEAN, true); // has cancel reason
                modalFormResponse.write(Types.BYTE, (byte) ModalFormCancelReason.UserBusy.getValue()); // cancel reason
                modalFormResponse.sendToServer(BedrockProtocol.class);
                wrapper.cancel();
                return;
            }

            final Form form;
            try {
                form = FormSerializer.deserialize(BedrockUiText.formCaptions(data));
            } catch (final Throwable e) { // Bedrock client shows error modal form
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Error while deserializing form data: " + data, e);
                wrapper.cancel();
                return;
            }
            final ResourcePackStorage resourcePackStorage = wrapper.user().get(ResourcePackStorage.class);
            form.setTranslator(resourcePackStorage.getTexts()::translateDisplayText);
            inventoryTracker.setCurrentForm(IntObjectPair.of(id, form));

            final Identifier responseIdentifier = Identifier.of("viabedrock", "form/" + id);
            final CompoundTag exitButtonAdditions = new CompoundTag();
            exitButtonAdditions.putBoolean("exit", true);
            final ActionButton exitButton = new ActionButton(new StringComponent(resourcePackStorage.getTexts().get("gui.close")), DIALOG_BUTTON_WIDTH, new CustomAllAction(responseIdentifier, exitButtonAdditions));

            final Dialog dialog;
            if (form instanceof ModalForm modalForm) {
                final MultiActionDialog actionDialog = new MultiActionDialog(TextUtil.stringToTextComponent(form.getTitle()), true, false, AfterAction.CLOSE, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), exitButton, 1);
                addTextToDialog(wrapper.user(), actionDialog, modalForm.getText());
                final CompoundTag button1Additions = new CompoundTag();
                button1Additions.putInt("button_id", 0);
                actionDialog.getActions().add(new ActionButton(buttonLabel(modalForm.getButton1()), DIALOG_BUTTON_WIDTH, new CustomAllAction(responseIdentifier, button1Additions)));
                final CompoundTag button2Additions = new CompoundTag();
                button2Additions.putInt("button_id", 1);
                actionDialog.getActions().add(new ActionButton(buttonLabel(modalForm.getButton2()), DIALOG_BUTTON_WIDTH, new CustomAllAction(responseIdentifier, button2Additions)));
                dialog = actionDialog;
            } else if (form instanceof ActionForm actionForm) {
                if (Arrays.stream(actionForm.getElements()).noneMatch(ButtonFormElement.class::isInstance)) {
                    final NoticeDialog noticeDialog = new NoticeDialog(TextUtil.stringToTextComponent(form.getTitle()), true, false, AfterAction.CLOSE, new ArrayList<>(), new ArrayList<>(), exitButton);
                    addTextToDialog(wrapper.user(), noticeDialog, actionForm.getText());
                    for (FormElement element : actionForm.getElements()) {
                        if (element instanceof HeaderFormElement header) {
                            addTextToDialog(wrapper.user(), noticeDialog, header.getText());
                        } else if (element instanceof LabelFormElement label) {
                            addTextToDialog(wrapper.user(), noticeDialog, label.getText());
                        }
                    }
                    dialog = noticeDialog;
                } else {
                    final MultiActionDialog actionDialog = new MultiActionDialog(TextUtil.stringToTextComponent(form.getTitle()), true, false, AfterAction.CLOSE, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), exitButton, 1);
                    addTextToDialog(wrapper.user(), actionDialog, actionForm.getText());
                    final boolean hasVisibleButtons = Arrays.stream(actionForm.getElements()).anyMatch(element -> element instanceof ButtonFormElement button && !placeholderButton(button));
                    int buttonIndex = 0;
                    for (int elementIndex = 0; elementIndex < actionForm.getElements().length; elementIndex++) {
                        final FormElement element = actionForm.getElements()[elementIndex];
                        if (element instanceof ButtonFormElement button) {
                            if (!hasVisibleButtons || !placeholderButton(button)) {
                                final CompoundTag buttonAdditions = new CompoundTag();
                                buttonAdditions.putInt("button_id", buttonIndex);
                                actionDialog.getActions().add(new ActionButton(buttonLabel(button, buttonIndex), DIALOG_BUTTON_WIDTH, new CustomAllAction(responseIdentifier, buttonAdditions)));
                            }
                            buttonIndex++;
                        } else if (element instanceof HeaderFormElement header) {
                            addTextToDialog(wrapper.user(), actionDialog, header.getText());
                        } else if (element instanceof LabelFormElement label) {
                            addTextToDialog(wrapper.user(), actionDialog, label.getText());
                        } else if (element instanceof DividerFormElement) {
                            // No op
                        } else {
                            throw new IllegalArgumentException("Unhandled form element type: " + element.getClass().getSimpleName());
                        }
                    }
                    dialog = actionDialog;
                }
            } else if (form instanceof CustomForm customForm) {
                final MultiActionDialog actionDialog = new MultiActionDialog(TextUtil.stringToTextComponent(form.getTitle()), true, false, AfterAction.CLOSE, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), exitButton, 1);
                for (int elementIndex = 0; elementIndex < customForm.getElements().length; elementIndex++) {
                    final FormElement element = customForm.getElements()[elementIndex];
                    final String inputKey = String.valueOf(elementIndex);
                    if (element instanceof CheckboxFormElement checkbox) {
                        final BooleanInput booleanInput = new BooleanInput(TextUtil.stringToTextComponent(checkbox.getText()));
                        booleanInput.setInitial(checkbox.getDefaultValue());
                        actionDialog.getInputs().add(new Input(inputKey, booleanInput));
                    } else if (element instanceof DropdownFormElement dropdown) {
                        final SingleOptionInput singleOptionInput = new SingleOptionInput(new ArrayList<>(dropdown.getOptions().length), TextUtil.stringToTextComponent(dropdown.getText()));
                        for (int dropdownIndex = 0; dropdownIndex < dropdown.getOptions().length; dropdownIndex++) {
                            final String option = dropdown.getOptions()[dropdownIndex];
                            singleOptionInput.getOptions().add(new SingleOptionInput.Entry(String.valueOf(dropdownIndex), TextUtil.stringToTextComponent(option), dropdownIndex == dropdown.getDefaultOption()));
                        }
                        actionDialog.getInputs().add(new Input(inputKey, singleOptionInput));
                    } else if (element instanceof SliderFormElement slider) {
                        final NumberRangeInput numberRangeInput = new NumberRangeInput(TextUtil.stringToTextComponent(slider.getText()), new NumberRangeInput.Range(slider.getMin(), slider.getMax(), slider.getDefaultValue(), slider.getStep()));
                        actionDialog.getInputs().add(new Input(inputKey, numberRangeInput));
                    } else if (element instanceof StepSliderFormElement stepSlider) {
                        final SingleOptionInput singleOptionInput = new SingleOptionInput(new ArrayList<>(stepSlider.getSteps().length), TextUtil.stringToTextComponent(stepSlider.getText()));
                        for (int stepIndex = 0; stepIndex < stepSlider.getSteps().length; stepIndex++) {
                            final String step = stepSlider.getSteps()[stepIndex];
                            final String stepKey = String.valueOf(stepIndex);
                            singleOptionInput.getOptions().add(new SingleOptionInput.Entry(stepKey, TextUtil.stringToTextComponent(step), stepIndex == stepSlider.getDefaultStep()));
                        }
                        actionDialog.getInputs().add(new Input(inputKey, singleOptionInput));
                    } else if (element instanceof TextFieldFormElement textField) {
                        final TextInput textInput = new TextInput(TextUtil.stringToTextComponent(textField.getText()));
                        textInput.setMaxLength(100);
                        textInput.setInitial(textField.getDefaultValue());
                        actionDialog.getInputs().add(new Input(inputKey, textInput));
                    } else if (element instanceof HeaderFormElement header) {
                        addTextToDialog(wrapper.user(), actionDialog, header.getText());
                    } else if (element instanceof LabelFormElement label) {
                        addTextToDialog(wrapper.user(), actionDialog, label.getText());
                    } else if (element instanceof DividerFormElement) {
                        if (wrapper.user().getProtocolInfo().protocolVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_6)) {
                            final TextInput textInput = new TextInput(new StringComponent());
                            textInput.setLabelVisible(false);
                            textInput.setMaxLength(Integer.MAX_VALUE);
                            textInput.setMultiline(new TextInput.MultilineOptions(null, 1));
                            actionDialog.getInputs().add(new Input("dummy", textInput));
                        }
                    } else {
                        throw new IllegalArgumentException("Unhandled form element type: " + element.getClass().getSimpleName());
                    }
                }
                actionDialog.getActions().add(new ActionButton(TextUtil.stringToTextComponent(resourcePackStorage.getTexts().get("gui.submit")), DIALOG_BUTTON_WIDTH, new CustomAllAction(responseIdentifier, null)));
                dialog = actionDialog;
            } else {
                throw new IllegalArgumentException("Unhandled form type: " + form.getClass().getSimpleName());
            }

            wrapper.write(Types.TRUSTED_COMPOUND_TAG_HOLDER, Holder.of((CompoundTag) DialogSerializer.V1_21_6.getDirectCodec().serialize(NbtConverter_v1_21_5.INSTANCE, dialog).get())); // dialog data
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CLOSE_FORM, ClientboundPackets26_3.CLEAR_DIALOG, wrapper -> {
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            if (inventoryTracker.getCurrentForm() != null) {
                inventoryTracker.closeCurrentForm();
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.PLAYER_HOTBAR, ClientboundPackets26_3.SET_HELD_SLOT, wrapper -> {
            final InventoryContainer inventoryContainer = wrapper.user().get(InventoryTracker.class).getInventoryContainer();
            final int slot = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // selected slot
            final byte containerId = wrapper.read(Types.BYTE); // container id
            final boolean shouldSelectSlot = wrapper.read(Types.BOOLEAN); // should select slot
            if (containerId == inventoryContainer.containerId() && shouldSelectSlot && inventoryContainer.selectHotbarSlot(slot)) {
                wrapper.write(Types.VAR_INT, slot); // slot
            } else {
                wrapper.cancel();
                if (containerId != inventoryContainer.containerId()) { // Bedrock client doesn't render hotbar selection and held item anymore
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Tried to set hotbar slot with wrong container id: " + containerId);
                }
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.CONTAINER_REGISTRY_CLEANUP, null, wrapper -> {
            wrapper.cancel();
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            final FullContainerName[] removedContainers = wrapper.read(BedrockTypes.FULL_CONTAINER_NAME_ARRAY); // removed containers
            for (FullContainerName containerName : removedContainers) {
                inventoryTracker.removeDynamicContainer(containerName);
            }
        });
        protocol.registerClientbound(ClientboundBedrockPackets.PLAYER_ARMOR_DAMAGE, ClientboundPackets26_3.SET_EQUIPMENT, wrapper -> {
            if (!wrapper.user().get(GameSessionStorage.class).isInventoryServerAuthoritative()) {
                wrapper.cancel();
                return;
            }
            final int size = wrapper.read(BedrockTypes.UNSIGNED_VAR_INT); // size
            if (size <= 0) {
                wrapper.cancel();
                return;
            }
            final Container armorContainer = wrapper.user().get(InventoryTracker.class).getArmorContainer();

            wrapper.write(Types.VAR_INT, wrapper.user().get(EntityTracker.class).getClientPlayer().javaId()); // entity id
            for (int i = 0; i < size; i++) {
                final int rawArmorSlot = wrapper.read(BedrockTypes.VAR_INT); // armor slot
                final SharedTypes_Legacy_ArmorSlot armorSlot = SharedTypes_Legacy_ArmorSlot.getByValue(rawArmorSlot);
                if (armorSlot == null) { // Bedrock client ignores the whole packet if an unknown armor slot is sent
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Unknown SharedTypes_Legacy_ArmorSlot: " + rawArmorSlot);
                    wrapper.cancel();
                    return;
                }
                final short damage = wrapper.read(BedrockTypes.SHORT_LE); // damage

                final BedrockItem item = armorSlot.getValue() < armorContainer.size() ? armorContainer.getItem(armorSlot.getValue()) : BedrockItem.empty();
                if (!item.isEmpty()) {
                    if (item.tag() == null) {
                        item.setTag(new CompoundTag());
                    }
                    item.tag().putInt("Damage", damage);
                }

                final EquipmentSlot equipmentSlot = switch (armorSlot) {
                    case Head -> EquipmentSlot.HEAD;
                    case Torso -> EquipmentSlot.CHEST;
                    case Legs -> EquipmentSlot.LEGS;
                    case Feet -> EquipmentSlot.FEET;
                    case Body -> EquipmentSlot.BODY;
                };
                wrapper.write(Types.BYTE, (byte) (equipmentSlot.ordinal() | (i < (size - 1) ? Byte.MIN_VALUE : 0))); // slot
                wrapper.write(VersionedTypes.V26_3.item, wrapper.user().get(ItemRewriter.class).javaItem(item)); // item
            }
        });

        protocol.registerServerbound(ServerboundPackets26_3.CONTAINER_CLICK, null, wrapper -> {
            wrapper.cancel();
            final int containerId = wrapper.read(Types.VAR_INT); // container id
            final int revision = wrapper.read(Types.VAR_INT); // revision
            final short slot = wrapper.read(Types.SHORT); // slot
            final byte button = wrapper.read(Types.BYTE); // button
            final ContainerInput action = ContainerInput.values()[wrapper.read(Types.VAR_INT)]; // action

            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            if (containerId == ContainerID.CONTAINER_ID_INVENTORY.getValue()) {
                final boolean queued = inventoryTracker.requestInventoryOpenAndQueue(() -> {
                    final Container inventory = inventoryTracker.getContainerServerbound((byte) containerId);
                    if (inventory != null && !inventory.handleClick(revision, slot, button, action)) {
                        inventoryTracker.resyncJavaInventory();
                    }
                });
                if (!queued) {
                    inventoryTracker.resyncJavaInventory();
                }
                return;
            }
            if (inventoryTracker.getPendingCloseContainer() != null) {
                return;
            }
            final Container container = inventoryTracker.getContainerServerbound((byte) containerId);
            if (container == null) {
                return;
            }
            wrapper.user().get(InventoryRequestTracker.class).queueClick(() -> {
                if (inventoryTracker.getContainerServerbound((byte) containerId) == container
                    && !container.handleClick(revision, slot, button, action)) {
                    inventoryTracker.resyncJavaInventory();
                }
            });
        });
        protocol.registerServerbound(ServerboundPackets26_3.SET_CREATIVE_MODE_SLOT, null, wrapper -> {
            wrapper.cancel();
            final short slot = wrapper.read(Types.SHORT);
            final Item item = wrapper.read(VersionedTypes.V26_3.lengthPrefixedItem);
            InventoryRequestPackets.handleCreativeSlot(wrapper.user(), slot, item);
        });
        protocol.registerServerbound(ServerboundPackets26_3.CUSTOM_CLICK_ACTION, ServerboundBedrockPackets.MODAL_FORM_RESPONSE, wrapper -> {
            final String id = wrapper.read(Types.STRING); // id
            if (!(wrapper.read(Types.CUSTOM_CLICK_ACTION_TAG) instanceof CompoundTag payload)) {
                wrapper.cancel();
                return;
            }
            final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
            if (inventoryTracker.getCurrentContainer() instanceof CartographyContainer cartography
                && id.startsWith(CartographyContainer.NAME_RESPONSE_PREFIX)) {
                wrapper.cancel();
                cartography.handleNameResponse(id, payload);
                return;
            }
            if (inventoryTracker.getCurrentForm() == null) {
                wrapper.cancel();
                return;
            }

            final Form form = inventoryTracker.getCurrentForm().right();
            final int formId = inventoryTracker.getCurrentForm().leftInt();
            if (!id.equals("viabedrock:form/" + formId)) {
                wrapper.cancel();
                return;
            }

            if (!payload.getBoolean("exit") && (form instanceof ActionForm || form instanceof ModalForm)) {
                final long buttonCount = form instanceof ActionForm actionForm
                    ? Arrays.stream(actionForm.getElements()).filter(ButtonFormElement.class::isInstance).count() : 2;
                if (!(payload.get("button_id") instanceof IntTag button) || button.asInt() < 0 || button.asInt() >= buttonCount) {
                    wrapper.cancel();
                    return;
                }
            }

            inventoryTracker.setCurrentForm(null);
            if (payload.contains("exit") && payload.getBoolean("exit")) {
                wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, formId); // id
                wrapper.write(Types.BOOLEAN, false); // has response
                wrapper.write(Types.BOOLEAN, true); // has cancel reason
                wrapper.write(Types.BYTE, (byte) ModalFormCancelReason.UserClosed.getValue()); // cancel reason
                return;
            }

            if (form instanceof ModalForm modalForm) {
                modalForm.setClickedButton(payload.getInt("button_id"));
            } else if (form instanceof ActionForm actionForm) {
                actionForm.setClickedButton(payload.getInt("button_id"));
            } else if (form instanceof CustomForm customForm) {
                for (int elementIndex = 0; elementIndex < customForm.getElements().length; elementIndex++) {
                    final String inputKey = String.valueOf(elementIndex);
                    if (!payload.contains(inputKey)) {
                        continue;
                    }
                    final FormElement element = customForm.getElements()[elementIndex];
                    if (element instanceof CheckboxFormElement checkbox) {
                        checkbox.setChecked(payload.getBoolean(inputKey));
                    } else if (element instanceof DropdownFormElement dropdown) {
                        dropdown.setSelected(Integer.parseInt(payload.getString(inputKey)));
                    } else if (element instanceof SliderFormElement slider) {
                        slider.setCurrent(payload.getFloat(inputKey));
                    } else if (element instanceof StepSliderFormElement stepSlider) {
                        stepSlider.setSelected(Integer.parseInt(payload.getString(inputKey)));
                    } else if (element instanceof TextFieldFormElement textField) {
                        textField.setValue(payload.getString(inputKey));
                    }
                }
            } else {
                throw new IllegalArgumentException("Unhandled form type: " + form.getClass().getSimpleName());
            }

            wrapper.write(BedrockTypes.UNSIGNED_VAR_INT, formId); // id
            wrapper.write(Types.BOOLEAN, true); // has response
            wrapper.write(BedrockTypes.STRING, formResponse(form) + '\n'); // response
            wrapper.write(Types.BOOLEAN, false); // has cancel reason
        });
        protocol.registerServerbound(ServerboundPackets26_3.CONTAINER_CLOSE, ServerboundBedrockPackets.CONTAINER_CLOSE, new PacketHandlers() {
            @Override
            protected void register() {
                map(Types.VAR_INT, Types.BYTE); // container id
                create(Types.BYTE, (byte) ContainerType.NONE.getValue()); // type
                create(Types.BOOLEAN, false); // server initiated
                handler(wrapper -> {
                    final InventoryTracker inventoryTracker = wrapper.user().get(InventoryTracker.class);
                    final byte containerId = wrapper.get(Types.BYTE, 0);
                    final Byte bedrockContainerId = inventoryTracker.handleClientContainerClose(containerId);
                    if (bedrockContainerId == null) {
                        wrapper.cancel();
                        return;
                    }
                    if (bedrockContainerId != containerId) {
                        wrapper.set(Types.BYTE, 0, bedrockContainerId);
                    }
                });
            }
        });
        protocol.registerServerbound(ServerboundPackets26_3.EDIT_BOOK, null, wrapper -> {
            wrapper.cancel();
            final int slot = wrapper.read(Types.VAR_INT);
            final int pageCount = wrapper.read(Types.VAR_INT);
            if (pageCount < 0 || pageCount > 100) {
                return;
            }
            final List<String> pages = new ArrayList<>(pageCount);
            for (int index = 0; index < pageCount; index++) {
                final String page = wrapper.read(Types.STRING);
                if (page.length() > 1024) {
                    return;
                }
                pages.add(page);
            }
            final String title = wrapper.read(Types.BOOLEAN) ? wrapper.read(Types.STRING) : null;
            if (title != null && title.length() > 32) {
                return;
            }

            final InventoryContainer inventory = wrapper.user().get(InventoryTracker.class).getInventoryContainer();
            if (slot != inventory.getSelectedHotbarSlot()) {
                return;
            }
            final BedrockItem book = inventory.getItem(slot);
            final Integer bookId = wrapper.user().get(ItemRewriter.class).getItems().get("minecraft:writable_book");
            if (bookId == null || book.identifier() != bookId) {
                return;
            }
            final List<String> previousPages = new ArrayList<>();
            if (book.tag() != null && book.tag().get("pages") instanceof ListTag<?> existingPages) {
                for (Tag page : existingPages) {
                    previousPages.add(page instanceof CompoundTag content ? content.getString("text", "") : "");
                }
            }
            sendBookEdits(wrapper.user(), slot, previousPages, pages, title);
            final CompoundTag updatedTag = book.tag() == null ? new CompoundTag() : book.tag().copy();
            final ListTag<CompoundTag> updatedPages = new ListTag<>(CompoundTag.class);
            for (String page : pages) {
                final CompoundTag content = new CompoundTag();
                content.put("text", new StringTag(page));
                content.put("photoname", new StringTag(""));
                updatedPages.add(content);
            }
            updatedTag.put("pages", updatedPages);
            book.setTag(updatedTag);
        });
        protocol.registerServerbound(ServerboundPackets26_3.SET_CARRIED_ITEM, ServerboundBedrockPackets.MOB_EQUIPMENT, wrapper -> {
            final short slot = wrapper.read(Types.SHORT); // slot
            wrapper.user().get(InventoryTracker.class).getInventoryContainer().setSelectedHotbarSlot(slot, wrapper);
        });
        protocol.registerServerbound(ServerboundPackets26_3.PICK_ITEM_FROM_BLOCK, ServerboundBedrockPackets.BLOCK_PICK_REQUEST, wrapper -> {
            wrapper.passthroughAndMap(Types.BLOCK_POSITION1_14, BedrockTypes.BLOCK_POSITION); // position
            wrapper.passthrough(Types.BOOLEAN); // include data
            wrapper.write(Types.UNSIGNED_BYTE, (short) 9); // number of empty hotbar slots (vanilla client always sends 9)
        });
        protocol.registerServerbound(ServerboundPackets26_3.PICK_ITEM_FROM_ENTITY, ServerboundBedrockPackets.ENTITY_PICK_REQUEST, wrapper -> {
            final int entityId = wrapper.read(Types.VAR_INT); // entity id
            final boolean includeData = wrapper.read(Types.BOOLEAN); // include data

            final Entity entity = wrapper.user().get(EntityTracker.class).getEntityByJid(entityId);
            if (entity == null) {
                wrapper.cancel();
                return;
            }

            wrapper.write(BedrockTypes.LONG_LE, entity.uniqueId()); // entity unique id
            wrapper.write(Types.UNSIGNED_BYTE, (short) 9); // number of empty hotbar slots (vanilla client always sends 9)
            wrapper.write(Types.BOOLEAN, includeData); // include data
        });
    }

    private static TextComponent resolveContainerTitle(final UserConnection user, final ContainerType type, final long entityUniqueId,
                                                       final BedrockBlockEntity blockEntity, final String blockTag) {
        final ResourcePackStorage resourcePackStorage = user.get(ResourcePackStorage.class);
        if (entityUniqueId != -1L) {
            final EntityTracker entityTracker = user.get(EntityTracker.class);
            final Entity entity = entityTracker != null ? entityTracker.getEntityByUid(entityUniqueId) : null;
            if (entity != null && entity.name() != null && !entity.name().isEmpty()) {
                final String translated = resourcePackStorage != null ? resourcePackStorage.getTexts().translate(entity.name()) : entity.name();
                return TextUtil.stringToTextComponent(BedrockUiText.containerTitle(translated));
            }
            return switch (type) {
                case MINECART_CHEST -> new TranslationComponent("entity.minecraft.chest_minecart");
                case MINECART_HOPPER -> new TranslationComponent("entity.minecraft.hopper_minecart");
                case CHEST_BOAT -> new TranslationComponent("container.chestBoat");
                default -> new TranslationComponent("container.chest");
            };
        }
        if (blockEntity != null && blockEntity.tag() != null && blockEntity.tag().get("CustomName") instanceof StringTag customNameTag) {
            final String translated = resourcePackStorage != null ? resourcePackStorage.getTexts().translateDisplayText(customNameTag.getValue()) : customNameTag.getValue();
            return TextUtil.stringToTextComponent(BedrockUiText.containerTitle(translated));
        }
        if (type == ContainerType.CONTAINER && !isChestBlockTag(blockTag)) {
            return new TranslationComponent("container.chest");
        }
        if (blockTag != null) {
            return new TranslationComponent("container." + blockTag);
        }
        return switch (type) {
            case HOPPER, MINECART_HOPPER -> new TranslationComponent("container.hopper");
            case DISPENSER -> new TranslationComponent("container.dispenser");
            case DROPPER -> new TranslationComponent("container.dropper");
            case FURNACE -> new TranslationComponent("container.furnace");
            case BLAST_FURNACE -> new TranslationComponent("container.blast_furnace");
            case SMOKER -> new TranslationComponent("container.smoker");
            case BREWING_STAND -> new TranslationComponent("container.brewing");
            case ENCHANTMENT -> new TranslationComponent("container.enchant");
            case ANVIL -> new TranslationComponent("container.repair");
            case SMITHING_TABLE -> new TranslationComponent("container.upgrade");
            case WORKBENCH -> new TranslationComponent("container.crafting");
            case CARTOGRAPHY -> new TranslationComponent("container.cartography_table");
            case LOOM -> new TranslationComponent("container.loom");
            case LECTERN -> new TranslationComponent("container.lectern");
            case GRINDSTONE -> new TranslationComponent("container.grindstone");
            case STONECUTTER -> new TranslationComponent("container.stonecutter");
            case BEACON -> new TranslationComponent("container.beacon");
            case CRAFTER -> new TranslationComponent("container.crafter");
            case HORSE -> new TranslationComponent("entity.minecraft.horse");
            default -> new TranslationComponent("container.chest");
        };
    }

    private static void handleUpdateEquip(final PacketWrapper wrapper) {
        final byte containerId = wrapper.read(Types.BYTE);
        final ContainerType type = ContainerType.getByValue(wrapper.read(Types.BYTE));
        wrapper.read(BedrockTypes.VAR_INT); // size
        final long uniqueId = wrapper.read(BedrockTypes.VAR_LONG);
        final Object rawTag = wrapper.read(BedrockTypes.NETWORK_TAG);
        if (type != ContainerType.HORSE || !(rawTag instanceof CompoundTag equipment)) {
            wrapper.cancel();
            return;
        }
        final EntityTracker entities = wrapper.user().get(EntityTracker.class);
        final Entity entity = entities != null ? entities.getEntityByUid(uniqueId) : null;
        openHorseContainer(wrapper, containerId, entity, null, equipment);
    }

    private static void openHorseContainer(final PacketWrapper wrapper, final byte containerId, final Entity entity,
                                           final TextComponent title, final CompoundTag equipment) {
        final InventoryTracker tracker = wrapper.user().get(InventoryTracker.class);
        if (tracker.getCurrentContainer() instanceof HorseContainer horse && entity != null && horse.matches(containerId, entity.uniqueId())) {
            if (equipment != null) {
                horse.updateEquipment(equipment);
            }
            wrapper.cancel();
            return;
        }
        final HorseContainer horse = HorseContainer.create(wrapper.user(), containerId, entity, title);
        if (horse == null) {
            PacketFactory.sendBedrockContainerClose(wrapper.user(), containerId, ContainerType.NONE);
            wrapper.cancel();
            return;
        }
        if (equipment != null) {
            horse.updateEquipment(equipment);
        }
        tracker.openContainer(horse);
        horse.writeJavaOpen(wrapper);
    }

    private static ContainerType vehicleScreenType(final ContainerType type, final Entity entity) {
        if (entity == null || (type != ContainerType.CONTAINER && type != ContainerType.HOPPER) || entity.type() == null) {
            return type;
        }
        return switch (entity.type()) {
            case "minecraft:chest_boat" -> ContainerType.CHEST_BOAT;
            case "minecraft:chest_minecart" -> ContainerType.MINECART_CHEST;
            case "minecraft:hopper_minecart" -> ContainerType.MINECART_HOPPER;
            default -> type;
        };
    }

    private static TextComponent buttonLabel(final String text) {
        return TextUtil.stringToTextComponent(BedrockUiText.formLabel(text));
    }

    private static boolean placeholderButton(final ButtonFormElement button) {
        return buttonLabel(button.getText()).asUnformattedString().isBlank()
            && (button.getImage() == null || button.getImage().getValue() == null || button.getImage().getValue().isBlank());
    }

    private static TextComponent buttonLabel(final ButtonFormElement button, final int index) {
        final TextComponent label = buttonLabel(button.getText());
        if (!label.asUnformattedString().isBlank()) {
            return label;
        }
        if (button.getImage() != null && button.getImage().getValue() != null) {
            final String path = button.getImage().getValue().split("[?#]", 2)[0];
            final String name = path.substring(path.lastIndexOf('/') + 1)
                .replaceFirst("(?i)\\.(png|tga|jpe?g|webp)$", "")
                .replaceFirst("(?i)^(icon|button)[_-]+", "")
                .replaceAll("[_-]+", " ").strip();
            if (!name.isBlank()) {
                return buttonLabel(name);
            }
        }
        return new StringComponent("Option " + (index + 1));
    }

    private static String formResponse(final Form form) {
        if (!(form instanceof CustomForm customForm)) {
            return form.serializeResponse();
        }
        final JsonArray response = JsonParser.parseString(form.serializeResponse()).getAsJsonArray();
        final FormElement[] elements = customForm.getElements();
        for (int index = 0; index < elements.length && index < response.size(); index++) {
            if (elements[index] instanceof SliderFormElement slider) {
                final float value = slider.getCurrent();
                if (value == Math.rint(value) && Math.abs(value) < (1L << 53)) {
                    response.set(index, new JsonPrimitive((long) value));
                }
            }
        }
        return response.toString();
    }

    private static void sendBookEdits(final UserConnection user, final int slot,
                                      final List<String> previousPages, final List<String> pages, final String title) {
        for (int index = 0; index < pages.size(); index++) {
            if (index < previousPages.size() && pages.get(index).equals(previousPages.get(index))) {
                continue;
            }
            final PacketWrapper edit = PacketWrapper.create(ServerboundBedrockPackets.BOOK_EDIT, user);
            edit.write(BedrockTypes.VAR_INT, slot);
            edit.write(Types.UNSIGNED_BYTE, (short) (index < previousPages.size() ? 0 : 1));
            edit.write(BedrockTypes.VAR_INT, index);
            edit.write(BedrockTypes.STRING, pages.get(index));
            edit.write(BedrockTypes.STRING, ""); // photo name
            edit.sendToServer(BedrockProtocol.class);
        }
        for (int index = previousPages.size() - 1; index >= pages.size(); index--) {
            final PacketWrapper edit = PacketWrapper.create(ServerboundBedrockPackets.BOOK_EDIT, user);
            edit.write(BedrockTypes.VAR_INT, slot);
            edit.write(Types.UNSIGNED_BYTE, (short) 2); // delete page
            edit.write(BedrockTypes.VAR_INT, index);
            edit.sendToServer(BedrockProtocol.class);
        }
        if (title != null) {
            final PacketWrapper finish = PacketWrapper.create(ServerboundBedrockPackets.BOOK_EDIT, user);
            finish.write(BedrockTypes.VAR_INT, slot);
            finish.write(Types.UNSIGNED_BYTE, (short) 4); // finalize
            finish.write(BedrockTypes.STRING, title);
            finish.write(BedrockTypes.STRING, user.getProtocolInfo().getUsername());
            finish.write(BedrockTypes.STRING, user.get(AuthData.class).getXuid());
            finish.sendToServer(BedrockProtocol.class);
        }
    }

    private static boolean isChestBlockTag(final String blockTag) {
        return CustomBlockTags.CHEST.equals(blockTag)
            || CustomBlockTags.TRAPPED_CHEST.equals(blockTag)
            || CustomBlockTags.BARREL.equals(blockTag)
            || CustomBlockTags.SHULKER_BOX.equals(blockTag)
            || CustomBlockTags.ENDER_CHEST.equals(blockTag);
    }

    private static boolean isPairedChest(final BedrockBlockEntity blockEntity) {
        if (blockEntity == null || blockEntity.tag() == null
            || !(blockEntity.tag().get("pairx") instanceof IntTag pairX)
            || !(blockEntity.tag().get("pairz") instanceof IntTag pairZ)) {
            return false;
        }
        final long dx = (long) pairX.asInt() - blockEntity.position().x();
        final long dz = (long) pairZ.asInt() - blockEntity.position().z();
        return Math.abs(dx) + Math.abs(dz) == 1;
    }

    private static void writeOpenScreen(final PacketWrapper wrapper, final Container container) {
        final int menuId;
        if (container instanceof ChestContainer && container.javaSize() >= 9 && container.javaSize() <= 54) {
            menuId = BedrockProtocol.MAPPINGS.getJavaMenuId("minecraft:generic_9x" + (container.javaSize() / 9));
        } else {
            menuId = BedrockProtocol.MAPPINGS.getBedrockToJavaContainers().get(container.type());
        }
        wrapper.write(Types.VAR_INT, Byte.toUnsignedInt(container.javaContainerId())); // container id
        wrapper.write(Types.VAR_INT, menuId); // type
        wrapper.write(Types.TAG, TextUtil.textComponentToNbt(container.title())); // title
    }

    private static void addTextToDialog(final UserConnection userConnection, final Dialog dialog, final String text) {
        if (dialog.getInputs().isEmpty()) {
            dialog.getBody().add(new PlainMessageBody(TextUtil.stringToTextComponent(text)));
        } else {
            if (userConnection.getProtocolInfo().protocolVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_6)) {
                for (String line : BedrockTextUtils.split(text, "\n")) {
                    final TextInput textInput = new TextInput(TextUtil.stringToTextComponent(line));
                    textInput.setMaxLength(Integer.MAX_VALUE);
                    textInput.setMultiline(new TextInput.MultilineOptions(null, 1));
                    dialog.getInputs().add(new Input("dummy", textInput));
                }
            } else { // VB compatibility
                dialog.getInputs().add(new Input("dummy", new BooleanInput(TextUtil.stringToTextComponent(text))));
            }
        }
    }

    private InventoryPackets() {
    }

}
