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
package net.raphimc.viabedrock.test;

import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntArrayTag;
import com.viaversion.nbt.tag.LongArrayTag;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.connection.UserConnectionImpl;
import com.viaversion.viaversion.protocol.packet.PacketWrapperImpl;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.raphimc.viabedrock.api.chunk.light.BlockLightData;
import net.raphimc.viabedrock.api.chunk.light.ChunkLighting;
import net.raphimc.viabedrock.api.model.container.block.CraftingTableContainer;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;
import net.raphimc.viabedrock.api.resourcepack.http.ResourcePackHttpServer;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.HudElement;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemStackNetResult;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackResponseInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackResponseSlotInfo;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.storage.ClientVisualsStorage;
import net.raphimc.viabedrock.protocol.types.InventoryTypes;
import net.raphimc.viabedrock.protocol.types.inventory.ItemStackActionType;
import net.raphimc.viabedrock.protocol.types.inventory.ItemStackResponseType;
import net.raphimc.viabedrock.tool.ToolPlatform;

import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.util.Arrays;
import java.util.HexFormat;

public final class ParityRegressionTest {

    public static void main(final String[] args) throws Throwable {
        ToolPlatform.init();
        try {
            verifyInventoryWireFormat();
            verifyLighting();
            verifyStablePackConversion();
            verifyWorkbenchSlots();
            verifyClientVisuals();
            verifyPackDelivery();
        } finally {
            ToolPlatform.shutdown();
        }
        System.out.println("Passed inventory codecs, chunk lighting, workbench slots, client visuals, and HTTP resource pack checks.");
    }

    private static void verifyInventoryWireFormat() {
        final ByteBuf output = Unpooled.buffer();
        try {
            new ItemStackActionType().write(output, new ItemStackRequestAction.CraftRecipeAction(300, 1));
            final byte[] bytes = new byte[output.readableBytes()];
            output.readBytes(bytes);
            require(HexFormat.of().formatHex(bytes).equals("0a0cac0201"), "Craft request variant, wire type, and recipe ID");
        } finally {
            output.release();
        }

        final ByteBuf response = buffer("000501011c000201010000000000020204010e0001017806");
        try {
            final ItemStackResponseInfo info = new ItemStackResponseType().read(response);
            require(info.requestId() == -3 && info.result() == ItemStackNetResult.Success, "Success response header");
            final ItemStackResponseSlotInfo empty = info.containers().get(0).slots().get(0);
            final ItemStackResponseSlotInfo filled = info.containers().get(0).slots().get(1);
            require(empty.amount() == 0 && empty.itemNetId() == 0 && empty.filteredCustomName() == null, "Empty response slot optionals");
            require(filled.amount() == 4 && filled.itemNetId() == 7 && "x".equals(filled.filteredCustomName()) && filled.durability() == 3, "Filled response slot");
            require(!response.isReadable(), "Response bytes completely consumed");
        } finally {
            response.release();
        }

        final ByteBuf rejected = buffer("010300");
        try {
            final ItemStackResponseInfo info = new ItemStackResponseType().read(rejected);
            require(info.requestId() == -2 && info.result() == ItemStackNetResult.Error && info.containers().isEmpty() && !rejected.isReadable(), "Rejection response");
        } finally {
            rejected.release();
        }

        final ByteBuf ingredient = buffer("01046e616d650f6d696e6563726166743a73746f6e650002");
        try {
            final ItemDescriptor parsed = InventoryTypes.ITEM_DESCRIPTOR_TYPE.read(ingredient);
            require(parsed instanceof ItemDescriptor.DeferredDescriptor named && named.fullName().equals("minecraft:stone") && named.amount() == 1 && !ingredient.isReadable(), "Named recipe ingredient");
        } finally {
            ingredient.release();
        }
    }

    private static void verifyLighting() {
        final CompoundTag tag = new CompoundTag();
        tag.put("states", new IntArrayTag(new int[] {0, 15, 14 << 4}));
        tag.put("faces", new IntArrayTag(new int[6]));
        tag.putInt("shape_count", 1);
        tag.put("occlusion", new LongArrayTag(new long[0]));
        final BlockLightData data = new BlockLightData(tag, 3);
        final ChunkLighting light = new ChunkLighting(data, 16, true);
        light.reset();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < ChunkLighting.WIDTH; z++) {
                light.fillRow(0, y, z, ChunkLighting.WIDTH, data.traits(y == 10 ? 1 : 0));
            }
        }
        light.setBlock(ChunkLighting.BORDER - 1, 8, ChunkLighting.BORDER, data.traits(2));
        final EmbeddedChannel channel = new EmbeddedChannel();
        try {
            final PacketWrapper packet = new PacketWrapperImpl(ClientboundPackets26_3.LIGHT_UPDATE, null, new UserConnectionImpl(channel, true));
            light.write(packet);
            require(packet.get(Types.BIT_SET, 0).get(1) && packet.get(Types.BIT_SET, 1).get(1), "Initial sky and block light masks");
            final byte[] sky = packet.get(Types.BYTE_ARRAY_PRIMITIVE, 0);
            final byte[] block = packet.get(Types.BYTE_ARRAY_PRIMITIVE, 2);
            require(lightAt(sky, 0, 15, 0) == 15 && lightAt(sky, 0, 8, 0) == 0, "Skylight stops at an opaque roof");
            require(lightAt(block, 0, 8, 0) == 13 && lightAt(block, 0, 10, 0) == 0, "Torch light crosses chunk boundaries and stops at opaque blocks");

            light.setBlock(ChunkLighting.BORDER - 1, 8, ChunkLighting.BORDER, data.traits(0));
            final PacketWrapper updated = new PacketWrapperImpl(ClientboundPackets26_3.LIGHT_UPDATE, null, new UserConnectionImpl(channel, true));
            light.write(updated);
            require(updated.get(Types.BIT_SET, 1).isEmpty() && updated.get(Types.BIT_SET, 3).get(1), "Removing a light source clears the previously sent section");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyStablePackConversion() throws Exception {
        final String manifest = """
            {"format_version":2,"header":{"uuid":"67faa783-cb26-482d-9a80-327205cce4d9","version":[1,0,0],"name":"Test"},
             "dependencies":[{"uuid":"e387f08c-32c2-4145-aec7-f4f1724a695e","version":[2,0,0]}]}
            """;
        final InMemoryContent first = new InMemoryContent();
        first.putString("test/manifest.json", manifest);
        first.putString("test/textures/value", "base");
        first.putString("test/subpacks/alternate/textures/value", "alternate");
        final InMemoryContent second = new InMemoryContent();
        second.putString("test/subpacks/alternate/textures/value", "alternate");
        second.putString("test/textures/value", "base");
        second.putString("test/manifest.json", manifest);
        require(Arrays.equals(first.toZip(), second.toZip()), "Zip bytes are independent of insertion order");
        final ResourcePack pack = new ResourcePack(new ZipContent(first.toZip()));
        require(pack.dependencies().size() == 1 && pack.dependencies().get(0).version().equals("2.0.0"), "Dependency parsed from the pack manifest");
        require("alternate".equals(pack.selectSubpack("alternate").content().getString("textures/value")), "Selected subpack overlays base files");
        require("base".equals(pack.content().getString("textures/value")), "Subpack selection leaves the shared base pack intact");
    }

    private static void verifyWorkbenchSlots() {
        final EmbeddedChannel channel = new EmbeddedChannel();
        try {
            final CraftingTableContainer grid = new CraftingTableContainer(new UserConnectionImpl(channel, true), (byte) 4, null, new BlockPosition(0, 64, 0));
            final BedrockItem[] items = BedrockItem.emptyArray(10);
            items[0] = new BedrockItem(1);
            items[1] = new BedrockItem(2);
            require(grid.setItems(items) && grid.getItem(50).identifier() == 1 && grid.getItem(32).identifier() == 2, "Bulk workbench content maps stored slots to Bedrock UI offsets");
            require(!grid.hasBedrockSlot(0) && grid.hasBedrockSlot(40), "Workbench slot validation");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyClientVisuals() {
        final ClientVisualsStorage visuals = new ClientVisualsStorage();
        visuals.setHudVisibility((1 << HudElement.Health.getValue()) | (1 << HudElement.Armor.getValue()), true);
        visuals.setHudVisibility(1 << HudElement.Health.getValue(), false);
        require(!visuals.isHudHidden(HudElement.Health) && visuals.isHudHidden(HudElement.Armor), "HUD reset applies to the requested element only");
        visuals.addCameraShake(Float.NaN, 10, false);
        visuals.addCameraShake(6, 10, true);
        require(visuals.cameraShakes().size() == 1 && visuals.cameraShakes().get(0).intensity() == 4, "Camera shake validates and clamps intensity");
        visuals.stopCameraShake();
        require(visuals.cameraShakes().isEmpty(), "Camera shake stop clears active effects");
    }

    private static void verifyPackDelivery() throws Exception {
        final ResourcePackHttpServer server = new ResourcePackHttpServer(new InetSocketAddress("127.0.0.1", 0));
        final EmbeddedChannel channel = new EmbeddedChannel();
        try {
            final InetSocketAddress address = (InetSocketAddress) server.getChannel().localAddress();
            final byte[] expected = {1, 2, 3, 4};
            final String token = server.addPack(new UserConnectionImpl(channel, true), expected).toString();
            final HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:" + address.getPort() + "/?token=" + token).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            try (var body = connection.getInputStream()) {
                require(connection.getContentLength() == expected.length && Arrays.equals(body.readAllBytes(), expected), "Resource pack HTTP length and body");
            } finally {
                connection.disconnect();
            }
        } finally {
            channel.finishAndReleaseAll();
            server.stop();
        }
    }

    private static int lightAt(final byte[] section, final int x, final int y, final int z) {
        return (section[(y * 16 + z) * 8 + (x >> 1)] >> ((x & 1) * 4)) & 15;
    }

    private static ByteBuf buffer(final String hex) {
        return Unpooled.wrappedBuffer(HexFormat.of().parseHex(hex));
    }

    private static void require(final boolean condition, final String description) {
        if (!condition) {
            throw new AssertionError(description);
        }
    }

    private ParityRegressionTest() {
    }

}
