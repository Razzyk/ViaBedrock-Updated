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
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.libs.mcstructs.text.TextComponent;

import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.generated.bedrock.CustomBlockTags;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;

import java.util.Arrays;

public class ChestContainer extends Container {

    private final boolean isBarrel;
    private final boolean isShulkerBox;
    private long ownerId = -1L;

    public ChestContainer(final UserConnection user, final byte containerId, final TextComponent title, final BlockPosition position, final int size) {
        this(user, containerId, ContainerType.CONTAINER, title, position, size);
    }

    public ChestContainer(final UserConnection user, final byte containerId, final ContainerType type, final TextComponent title, final BlockPosition position, final int size) {
        super(user, containerId, type, title, position, size, CustomBlockTags.CHEST, CustomBlockTags.TRAPPED_CHEST, CustomBlockTags.BARREL, CustomBlockTags.SHULKER_BOX, CustomBlockTags.ENDER_CHEST);

        final ChunkTracker tracker = user.get(ChunkTracker.class);
        final BlockStateRewriter blockStateRewriter = user.get(BlockStateRewriter.class);
        if (position != null && tracker != null && blockStateRewriter != null) {
            final int blockState = tracker.getBlockState(position);
            final String tag = blockStateRewriter.tag(blockState);
            this.isBarrel = CustomBlockTags.BARREL.equals(tag);
            this.isShulkerBox = CustomBlockTags.SHULKER_BOX.equals(tag);
        } else {
            this.isBarrel = false;
            this.isShulkerBox = false;
        }
    }

    private ChestContainer(final UserConnection user, final byte containerId, final ContainerType type, final TextComponent title, final BlockPosition position, final int size, final boolean isBarrel, final boolean isShulkerBox) {
        super(user, containerId, type, title, position, size, CustomBlockTags.CHEST, CustomBlockTags.TRAPPED_CHEST, CustomBlockTags.BARREL, CustomBlockTags.SHULKER_BOX, CustomBlockTags.ENDER_CHEST);
        this.isBarrel = isBarrel;
        this.isShulkerBox = isShulkerBox;
    }

    public ChestContainer withSize(final int size) {
        final ChestContainer resized = new ChestContainer(this.user, this.containerId, this.type, this.title, this.position, size, this.isBarrel, this.isShulkerBox);
        resized.setOwnerId(this.ownerId);
        return resized;
    }

    public long ownerId() {
        return this.ownerId;
    }

    public void setOwnerId(final long ownerId) {
        this.ownerId = ownerId;
    }

    @Override
    public int javaSize() {
        return ((this.size() + 8) / 9) * 9;
    }

    @Override
    public Item[] getJavaItems() {
        if (this.size() == this.javaSize()) {
            return super.getJavaItems();
        }
        final BedrockItem[] items = Arrays.copyOf(this.getItems(), this.javaSize());
        Arrays.fill(items, this.size(), items.length, BedrockItem.empty());
        return this.user.get(ItemRewriter.class).javaItems(items);
    }

    @Override
    public boolean handleClick(final int revision, final short javaSlot, final byte button, final ContainerInput action) {
        return (javaSlot < this.size() || javaSlot >= this.javaSize()) && super.handleClick(revision, javaSlot, button, action);
    }

    @Override
    public FullContainerName getFullContainerName(final int slot) {
        if (this.isShulkerBox) {
            return new FullContainerName(ContainerEnumName.ShulkerBoxContainer, null);
        } else if (this.isBarrel) {
            return new FullContainerName(ContainerEnumName.BarrelContainer, null);
        } else {
            return new FullContainerName(ContainerEnumName.LevelEntityContainer, null);
        }
    }

}
