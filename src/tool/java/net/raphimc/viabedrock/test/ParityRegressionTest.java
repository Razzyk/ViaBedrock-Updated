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

import com.sun.net.httpserver.HttpServer;
import com.vdurmont.semver4j.Semver;
import com.viaversion.nbt.tag.CompoundTag;
import com.viaversion.nbt.tag.IntTag;
import com.viaversion.nbt.tag.IntArrayTag;
import com.viaversion.nbt.tag.ListTag;
import com.viaversion.nbt.tag.LongArrayTag;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.data.StructuredDataKey;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_3;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.minecraft.item.Item;
import com.viaversion.viaversion.api.protocol.packet.Direction;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.connection.UserConnectionImpl;
import com.viaversion.viaversion.exception.CancelException;
import com.viaversion.viaversion.libs.gson.JsonArray;
import com.viaversion.viaversion.libs.gson.JsonObject;
import com.viaversion.viaversion.protocol.ProtocolPipelineImpl;
import com.viaversion.viaversion.protocol.packet.PacketWrapperImpl;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ServerboundPackets26_3;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.raphimc.viabedrock.api.chunk.blockstate.RuntimeBlockPalette;
import net.raphimc.viabedrock.api.chunk.light.BlockLightData;
import net.raphimc.viabedrock.api.chunk.light.ChunkLighting;
import net.raphimc.viabedrock.api.model.BedrockBlockState;
import net.raphimc.viabedrock.api.model.BlockState;
import net.raphimc.viabedrock.api.io.BlobDb;
import net.raphimc.viabedrock.api.model.container.ChestContainer;
import net.raphimc.viabedrock.api.model.container.CraftingGrid;
import net.raphimc.viabedrock.api.model.container.HorseContainer;
import net.raphimc.viabedrock.api.model.container.block.BrewingStandContainer;
import net.raphimc.viabedrock.api.model.container.block.CartographyContainer;
import net.raphimc.viabedrock.api.model.container.block.CrafterContainer;
import net.raphimc.viabedrock.api.model.container.block.CraftingTableContainer;
import net.raphimc.viabedrock.api.model.container.block.FurnaceContainer;
import net.raphimc.viabedrock.api.model.container.block.LecternContainer;
import net.raphimc.viabedrock.api.model.container.block.LoomContainer;
import net.raphimc.viabedrock.api.model.container.dynamic.BundleContainer;
import net.raphimc.viabedrock.api.model.container.entity.MerchantContainer;
import net.raphimc.viabedrock.api.model.entity.BoatEntity;
import net.raphimc.viabedrock.api.model.entity.ClientPlayerEntity;
import net.raphimc.viabedrock.api.model.entity.Entity;
import net.raphimc.viabedrock.api.model.entity.PlayerEntity;
import net.raphimc.viabedrock.api.model.scoreboard.ScoreboardEntry;
import net.raphimc.viabedrock.api.model.scoreboard.ScoreboardObjective;
import net.raphimc.viabedrock.api.resourcepack.ResourcePack;
import net.raphimc.viabedrock.api.resourcepack.ResourcePackStack;
import net.raphimc.viabedrock.api.resourcepack.content.Content;
import net.raphimc.viabedrock.api.resourcepack.content.InMemoryContent;
import net.raphimc.viabedrock.api.resourcepack.content.ZipContent;
import net.raphimc.viabedrock.api.resourcepack.definition.AnimationDefinitions;
import net.raphimc.viabedrock.api.resourcepack.definition.EntityDefinitions;
import net.raphimc.viabedrock.api.resourcepack.http.BedrockPackDownloader;
import net.raphimc.viabedrock.api.resourcepack.http.ConvertedResourcePackCache;
import net.raphimc.viabedrock.api.resourcepack.http.ResourcePackHttpServer;
import net.raphimc.viabedrock.platform.ViaBedrockConfig;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.ClientboundBedrockPackets;
import net.raphimc.viabedrock.protocol.ServerboundBedrockPackets;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.Dimension;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.AbilitiesIndex;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorDataIds;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.IdentityDefinition_Type;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ActorLinkType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ActorEvent;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.SharedTypes_Legacy_ActorDamageCause;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.BossEventUpdateType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerEnumName;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerID;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ContainerType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.GameType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.HudElement;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemStackNetResult;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemStackRequestActionType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ItemVersion;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ObjectiveSortOrder;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.PlayerActionType;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.PositionTrackingDBServerBroadcastPacketPayload_Action;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.ScorePacketEntryAction;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.ContainerInput;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.InteractionHand;
import net.raphimc.viabedrock.protocol.data.enums.java.generated.PlayerActionAction;
import net.raphimc.viabedrock.protocol.data.generated.java.EntityDataFields;
import net.raphimc.viabedrock.protocol.model.BedrockItem;
import net.raphimc.viabedrock.protocol.model.BlockChangeEntry;
import net.raphimc.viabedrock.protocol.model.BlockProperties;
import net.raphimc.viabedrock.protocol.model.CustomBlockStates;
import net.raphimc.viabedrock.protocol.model.EntityLink;
import net.raphimc.viabedrock.protocol.model.FullContainerName;
import net.raphimc.viabedrock.protocol.model.ItemEntry;
import net.raphimc.viabedrock.protocol.model.PlayerAbilities;
import net.raphimc.viabedrock.protocol.model.Position2f;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.model.inventory.InventoryActionData;
import net.raphimc.viabedrock.protocol.model.inventory.InventorySource;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackRequestAction;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackResponseInfo;
import net.raphimc.viabedrock.protocol.model.inventory.ItemStackResponseSlotInfo;
import net.raphimc.viabedrock.protocol.model.inventory.TradeOffer;
import net.raphimc.viabedrock.protocol.model.recipe.ItemDescriptor;
import net.raphimc.viabedrock.protocol.model.recipe.RecipeType;
import net.raphimc.viabedrock.protocol.model.recipe.ShapedRecipe;
import net.raphimc.viabedrock.protocol.model.recipe.ShapelessRecipe;
import net.raphimc.viabedrock.protocol.packet.InteractionPackets;
import net.raphimc.viabedrock.protocol.rewriter.BlockStateRewriter;
import net.raphimc.viabedrock.protocol.rewriter.InventoryTransactionRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ItemRewriter;
import net.raphimc.viabedrock.protocol.rewriter.ResourcePackRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomAttachableResourceRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomSoundResourceRewriter;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.ServerBlockResourceRewriter;
import net.raphimc.viabedrock.protocol.storage.ChunkRadiusNegotiation;
import net.raphimc.viabedrock.protocol.storage.ChunkTracker;
import net.raphimc.viabedrock.protocol.storage.ClientSettingsStorage;
import net.raphimc.viabedrock.protocol.storage.ClientVisualsStorage;
import net.raphimc.viabedrock.protocol.storage.CraftingDataStorage;
import net.raphimc.viabedrock.protocol.storage.CraftingDataTracker;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;
import net.raphimc.viabedrock.protocol.storage.GameSessionStorage;
import net.raphimc.viabedrock.protocol.storage.InventoryRequestTracker;
import net.raphimc.viabedrock.protocol.storage.InventoryTracker;
import net.raphimc.viabedrock.protocol.storage.MapTracker;
import net.raphimc.viabedrock.protocol.storage.PositionTrackingStorage;
import net.raphimc.viabedrock.protocol.storage.ResourcePackDownloadTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackLoadStateTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import net.raphimc.viabedrock.protocol.storage.ScoreboardTracker;
import net.raphimc.viabedrock.protocol.storage.TrimDataStorage;
import net.raphimc.viabedrock.protocol.types.BedrockTypes;
import net.raphimc.viabedrock.protocol.types.InventoryTypes;
import net.raphimc.viabedrock.protocol.types.entitydata.EntityDataTypesBedrock;
import net.raphimc.viabedrock.protocol.types.inventory.ItemStackActionType;
import net.raphimc.viabedrock.protocol.types.inventory.ItemStackResponseType;
import net.raphimc.viabedrock.protocol.util.map.JavaMapPaletteUtil;
import net.raphimc.viabedrock.tool.ToolPlatform;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

public final class ParityRegressionTest {

    private static BedrockProtocol bedrockProtocol;

    public static void main(final String[] args) throws Throwable {
        ToolPlatform.init();
        BedrockProtocol.MAPPINGS.load();
        bedrockProtocol = new BedrockProtocol();
        bedrockProtocol.setClientVersion(ProtocolConstants.JAVA_VERSION);
        bedrockProtocol.setServerVersion(ProtocolVersion.unknown);
        bedrockProtocol.initialize();
        try {
            verifyInventoryWireFormat();
            verifyLighting();
            verifyStablePackConversion();
            verifyCustomSoundConversion();
            verifyWorkbenchSlots();
            verifyWorkstationContainers();
            verifyRecipeMirroringAndUnlocks();
            verifyVehicleLinks();
            verifyProtocolPacketTransforms();
            verifyClientVisuals();
            verifyCustomAnimations();
            verifyPackDelivery();
            verifyPackDownloadAndConversion();
            verifyServerBlockPack();
            verifyInventoryCraftingAndChests();
            verifyProtocol2225AndGameplayFixes();
            verifyRound2PackParity();
            verifyRound2InventoryParity();
            verifyRound2ProtocolAndWorldParity();
            verifyRound3PackMaterialization();
            verifyRound4BlockStateAndPalette();
            verifyRound4InventoryAndMiningParity();
        } finally {
            ToolPlatform.shutdown();
        }
        System.out.println("Passed inventory codecs, chunk lighting, workbench/workstation slots, recipe book, vehicles, camera/emotes, custom animations, HTTP/CDN/disk-cached packs, 2x2 crafting/chests/workstations/bundles/books, and Round 2-4 parity regression checks.");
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

    private static void verifyCustomSoundConversion() {
        final InMemoryContent bedrock = new InMemoryContent();
        bedrock.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"4f8d868d-b71c-41b2-9004-b03abeada7af","version":[1,0,0],"name":"Sound test"}}
            """);
        bedrock.putString("sounds/sound_definitions.json", """
            {"sound_definitions":{"test.chime":{"category":"ambient","sounds":["sounds/chime"]}}}
            """);
        final byte[] audio = {79, 103, 103, 83};
        bedrock.put("sounds/chime.ogg", audio);
        final ResourcePackStorage storage = new ResourcePackStorage(List.of(new ResourcePack(bedrock)));
        final List<Content> converted = new ArrayList<>();
        new CustomSoundResourceRewriter().submitTasks(storage, task -> converted.add(task.get()));
        final Content java = converted.get(0);
        final List<String> clips = java.getFilesDeep("assets/viabedrock/sounds/", ".ogg");
        require(clips.size() == 1 && Arrays.equals(audio, java.get(clips.get(0))), "Custom Ogg audio copied to Java pack");
        final String identifier = storage.getConvertedSounds().get("test.chime");
        require(identifier != null && java.getJson("assets/viabedrock/sounds.json").has(identifier.substring("viabedrock:".length())), "Translated sound identifier matches sounds.json");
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

        visuals.setCameraPresets(List.of(
            new ClientVisualsStorage.CameraPreset("minecraft:free", "", 0F, 64F, 0F, 15F, 90F, null, null, 4F, null, null),
            new ClientVisualsStorage.CameraPreset("custom:cinematic", "minecraft:free", 10F, null, null, null, null, new Position2f(0.5F, 0.25F), null, null, null, null)
        ));
        final ClientVisualsStorage.CameraPreset resolved = visuals.resolveCameraPreset(1);
        require(resolved != null && resolved.posX() == 10F && resolved.posY() == 64F && resolved.radius() == 4F, "Camera preset inherits missing fields from parent");
        visuals.applyCameraSet(1, new Position3f(10F, 70F, 20F), new Position2f(5F, 180F), null, null, null, 4, 0.5F);
        require(visuals.cameraState() != null && "custom:cinematic".equals(visuals.cameraState().presetName()), "Camera instruction activates preset state");
        visuals.setCameraFade(0F, 1F, 0.5F, 1F, 0F, 0F);
        require(visuals.cameraFade() != null && visuals.cameraFade().alpha(System.nanoTime()) > 0.9F, "Camera fade hold phase stays opaque");
        visuals.setCameraFov(60F, 0F, "linear");
        require(visuals.cameraFov() != null && visuals.cameraFov().targetFov() == 60F, "Camera FOV override stored");
        visuals.clearCamera();
        require(visuals.cameraState() == null && visuals.cameraFov() == null, "Camera clear resets active preset and FOV");

        visuals.recordEmote(42, "emote-uuid-1", 40, false);
        require(visuals.activeEmote(42) != null && "emote-uuid-1".equals(visuals.activeEmote(42).emoteId()), "Active emote recorded");
        final UUID piece = UUID.randomUUID();
        visuals.setPlayerEmotes(42, new UUID[] {piece});
        require(visuals.playerEmotes(42).size() == 1 && visuals.playerEmotes(42).get(0).equals(piece), "Player emote list stored");
    }

    private static void verifyWorkstationContainers() {
        final EmbeddedChannel channel = new EmbeddedChannel();
        try {
            final UserConnectionImpl user = new UserConnectionImpl(channel, true);
            final BrewingStandContainer brewing = new BrewingStandContainer(user, (byte) 5, null, new BlockPosition(0, 64, 0));
            require(brewing.getFullContainerName(0).name() == ContainerEnumName.BrewingStandInputContainer, "Brewing stand slot 0 is input ingredient");
            require(brewing.getFullContainerName(4).name() == ContainerEnumName.BrewingStandFuelContainer, "Brewing stand slot 4 is fuel");
            require(brewing.bedrockSlot(3) == 0 && brewing.bedrockSlot(4) == 4 && brewing.bedrockSlot(0) == 1, "Brewing stand Java-to-Bedrock slot mapping");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyRecipeMirroringAndUnlocks() {
        final EmbeddedChannel channel = new EmbeddedChannel();
        try {
            final UserConnectionImpl user = new UserConnectionImpl(channel, true);
            final CraftingDataTracker tracker = new CraftingDataTracker(user);
            user.put(tracker);

            final ItemDescriptor[][] axePattern = {
                {new ItemDescriptor.DefaultDescriptor(10, -1), new ItemDescriptor.DefaultDescriptor(10, -1)},
                {new ItemDescriptor.DefaultDescriptor(10, -1), new ItemDescriptor.DefaultDescriptor(20, -1)},
                {new ItemDescriptor.InvalidDescriptor(), new ItemDescriptor.DefaultDescriptor(20, -1)}
            };
            final ShapedRecipe axe = new ShapedRecipe("minecraft:stone_axe", UUID.randomUUID(), "crafting_table", 0, axePattern, List.of(new BedrockItem(30)), false);
            tracker.updateCraftingDataList(List.of(new CraftingDataStorage(RecipeType.SHAPED, 101, axe)), true);

            final CraftingTableContainer grid = new CraftingTableContainer(user, (byte) 2, null, new BlockPosition(0, 64, 0));
            // Place mirrored axe pattern (blade on right side)
            grid.setItem(grid.bedrockSlot(1), new BedrockItem(10));
            grid.setItem(grid.bedrockSlot(2), new BedrockItem(10));
            grid.setItem(grid.bedrockSlot(4), new BedrockItem(20));
            grid.setItem(grid.bedrockSlot(5), new BedrockItem(10));
            grid.setItem(grid.bedrockSlot(7), new BedrockItem(20));
            final CraftingDataStorage matched = tracker.getRecipeData(grid, "crafting_table");
            require(matched != null && matched.networkId() == 101, "Shaped recipes match horizontally mirrored layouts");
            require(tracker.getRecipeByNetworkId(101) != null && tracker.isUnlocked("minecraft:stone_axe"), "Recipe lookup and default unlock state");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyVehicleLinks() {
        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(user);
            pipeline.add(bedrockProtocol);
            final EntityTracker tracker = new EntityTracker(user);
            user.put(tracker);

            final PlayerAbilities abilities = new PlayerAbilities(1L, (byte) 0, (byte) 0, Map.of());
            final ClientPlayerEntity player = new ClientPlayerEntity(user, 100L, UUID.randomUUID(), abilities);
            tracker.addEntity(player, false);
            final Entity boat = tracker.addEntity(2L, 200L, "minecraft:boat", EntityTypes26_3.OAK_BOAT);
            final Entity pig = tracker.addEntity(3L, 300L, "minecraft:pig", EntityTypes26_3.PIG);

            InteractionPackets.applyEntityLink(user, new EntityLink(2L, 3L, ActorLinkType.Passenger, false, false, 0F));
            InteractionPackets.applyEntityLink(user, new EntityLink(2L, 1L, ActorLinkType.Riding, false, false, 0F));
            require(boat.passengers().size() == 2 && boat.passengers().get(0) == 1L && boat.passengers().get(1) == 3L, "Rider link occupies seat 0 ahead of passengers");
            require(player.mountEntityUniqueId() == 2L && player.isRidingControllingSeat(), "Client player tracks controlling mount unique ID");
            require(sentToClient.size() == 2, "Applying vehicle links emits Java SET_PASSENGERS packets");

            tracker.removeEntity(boat);
            require(player.mountEntityUniqueId() == -1L && !player.isRidingControllingSeat(), "Removing mounted vehicle clears client mount state");
            require(pig.mountEntityUniqueId() == -1L, "Removing mounted vehicle clears passenger mount state");
        } finally {
            sentToClient.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyProtocolPacketTransforms() throws Exception {
        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(user);
            pipeline.add(bedrockProtocol);
            user.getProtocolInfo().setServerState(State.PLAY);
            user.getProtocolInfo().setClientState(State.PLAY);

            final EntityTracker tracker = new EntityTracker(user);
            user.put(tracker);
            final PlayerAbilities abilities = new PlayerAbilities(1L, (byte) 0, (byte) 0, Map.of());
            final ClientPlayerEntity player = new ClientPlayerEntity(user, 100L, UUID.randomUUID(), abilities);
            tracker.addEntity(player, false);

            // Wire-test CAMERA_PRESETS (1 preset, protocol 2225 layout)
            final ByteBuf presetsBuf = Unpooled.buffer();
            try {
                BedrockTypes.UNSIGNED_VAR_INT.write(presetsBuf, 1);
                BedrockTypes.STRING.write(presetsBuf, "custom:intro");
                BedrockTypes.STRING.write(presetsBuf, "minecraft:free");
                presetsBuf.writeBoolean(true);
                BedrockTypes.FLOAT_LE.write(presetsBuf, 12.5F); // posX
                presetsBuf.writeBoolean(true);
                BedrockTypes.FLOAT_LE.write(presetsBuf, 70F); // posY
                presetsBuf.writeBoolean(true);
                BedrockTypes.FLOAT_LE.write(presetsBuf, -4F); // posZ
                for (int i = 0; i < 17; i++) {
                    presetsBuf.writeBoolean(false); // optional fields rotX through controlScheme
                }
                presetsBuf.writeBoolean(false); // applyInheritedStartingRotation
                presetsBuf.writeBoolean(false); // startingRotation
                transformClientbound(bedrockProtocol, user, ClientboundBedrockPackets.CAMERA_PRESETS, presetsBuf);
                require(!presetsBuf.isReadable(), "CAMERA_PRESETS bytes completely consumed");
                final ClientVisualsStorage visuals = user.get(ClientVisualsStorage.class);
                require(visuals.cameraPresets().size() == 1 && "custom:intro".equals(visuals.cameraPresets().get(0).name()), "CAMERA_PRESETS decoded preset");
            } finally {
                presetsBuf.release();
            }

            // Wire-test CAMERA_INSTRUCTION (Set + Fade + FieldOfView, protocol 2225 layout)
            final ByteBuf instrBuf = Unpooled.buffer();
            try {
                instrBuf.writeBoolean(true); // Set present
                BedrockTypes.INT_LE.write(instrBuf, 0); // presetIndex
                instrBuf.writeBoolean(false); // ease
                instrBuf.writeBoolean(false); // position
                instrBuf.writeBoolean(false); // rotation
                instrBuf.writeBoolean(false); // facing
                instrBuf.writeBoolean(false); // viewOffset
                instrBuf.writeBoolean(false); // entityOffset
                instrBuf.writeBoolean(false); // default
                instrBuf.writeBoolean(false); // ignoreStartingValuesComponent
                instrBuf.writeBoolean(false); // Clear
                instrBuf.writeBoolean(true); // Fade present
                instrBuf.writeBoolean(true); // TimeData present
                BedrockTypes.FLOAT_LE.write(instrBuf, 0F);
                BedrockTypes.FLOAT_LE.write(instrBuf, 1F);
                BedrockTypes.FLOAT_LE.write(instrBuf, 0.5F);
                instrBuf.writeBoolean(true); // Colour RGB present
                BedrockTypes.FLOAT_LE.write(instrBuf, 0.1F);
                BedrockTypes.FLOAT_LE.write(instrBuf, 0.2F);
                BedrockTypes.FLOAT_LE.write(instrBuf, 0.3F);
                instrBuf.writeBoolean(false); // Target
                instrBuf.writeBoolean(false); // RemoveTarget
                instrBuf.writeBoolean(true); // FieldOfView present
                BedrockTypes.FLOAT_LE.write(instrBuf, 55F);
                BedrockTypes.FLOAT_LE.write(instrBuf, 0.2F);
                BedrockTypes.STRING.write(instrBuf, "linear");
                instrBuf.writeBoolean(false); // clear
                instrBuf.writeBoolean(false); // Spline
                instrBuf.writeBoolean(false); // AttachToEntity
                instrBuf.writeBoolean(false); // DetachFromEntity
                transformClientbound(bedrockProtocol, user, ClientboundBedrockPackets.CAMERA_INSTRUCTION, instrBuf);
                require(!instrBuf.isReadable(), "CAMERA_INSTRUCTION bytes completely consumed");
                final ClientVisualsStorage visuals = user.get(ClientVisualsStorage.class);
                require(visuals.cameraState() != null && "custom:intro".equals(visuals.cameraState().presetName()), "CAMERA_INSTRUCTION applied preset");
                require(visuals.cameraFov() != null && visuals.cameraFov().targetFov() == 55F, "CAMERA_INSTRUCTION applied FOV");
            } finally {
                instrBuf.release();
            }

            // Wire-test EMOTE (protocol 2225 layout)
            final ByteBuf emoteBuf = Unpooled.buffer();
            try {
                BedrockTypes.UNSIGNED_VAR_LONG.write(emoteBuf, 100L);
                BedrockTypes.STRING.write(emoteBuf, "emote-wave");
                BedrockTypes.UNSIGNED_VAR_INT.write(emoteBuf, 60);
                BedrockTypes.STRING.write(emoteBuf, "xuid");
                BedrockTypes.STRING.write(emoteBuf, "");
                emoteBuf.writeByte(1);
                transformClientbound(bedrockProtocol, user, ClientboundBedrockPackets.EMOTE, emoteBuf);
                require(!emoteBuf.isReadable(), "EMOTE bytes completely consumed");
                require(user.get(ClientVisualsStorage.class).activeEmote(player.javaId()) != null, "EMOTE recorded for player");
                require(!sentToClient.isEmpty(), "EMOTE triggered Java swing animation packet");
            } finally {
                emoteBuf.release();
            }
        } finally {
            sentToClient.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
        }
    }

    private static void transformClientbound(final BedrockProtocol protocol, final UserConnectionImpl user,
                                             final ClientboundBedrockPackets packet, final ByteBuf buffer) throws Exception {
        final PacketWrapperImpl wrapper = new PacketWrapperImpl(packet.getId(), buffer, user);
        try {
            protocol.transform(Direction.CLIENTBOUND, State.PLAY, wrapper);
        } catch (final CancelException ignored) {
        }
    }

    private static void verifyCustomAnimations() {
        final InMemoryContent bedrock = new InMemoryContent();
        bedrock.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"91f8d3e4-8b2a-4c3e-9a4b-6f5d2a1b3c4d","version":[1,0,0],"name":"Animation test"}}
            """);
        bedrock.putString("animations/custom.animation.json", """
            {"format_version":"1.8.0","animations":{"animation.custom.bounce":{"loop":true,"animation_length":1.0,
             "bones":{"root":{"position":{"0.0":[0,0,0],"0.5":[0,16,0],"1.0":[0,0,0]},"rotation":{"0.0":[0,0,0],"1.0":[0,90,0]}}}}}}
            """);
        final ResourcePackStorage storage = new ResourcePackStorage(List.of(new ResourcePack(bedrock)));
        final AnimationDefinitions.AnimationDefinition anim = storage.getAnimations().get("animation.custom.bounce");
        require(anim != null && anim.loop() && anim.length() == 1F, "Custom animation parsed from animations/*.json");
        final AnimationDefinitions.PoseTransform halfway = anim.sampleRootPose(0.5F);
        require(Math.abs(halfway.ty() - 1F) < 0.01F && Math.abs(halfway.ry() - 45F) < 0.1F, "Animation keyframes interpolate translation and rotation");
    }

    private static void verifyPackDelivery() throws Exception {
        final ResourcePackHttpServer server = new ResourcePackHttpServer(new InetSocketAddress("127.0.0.1", 0));
        final ResourcePackHttpServer wildcardServer = new ResourcePackHttpServer(new InetSocketAddress("0.0.0.0", 0));
        final EmbeddedChannel channel = new EmbeddedChannel();
        try {
            final InetSocketAddress address = (InetSocketAddress) server.getChannel().localAddress();
            final byte[] expected = {1, 2, 3, 4};
            final String token = server.addPack(new UserConnectionImpl(channel, true), expected).toString();
            final String baseUrl = "http://127.0.0.1:" + address.getPort() + "/?token=" + token;
            final HttpURLConnection connection = (HttpURLConnection) new URL(baseUrl).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            try (var body = connection.getInputStream()) {
                require(connection.getContentLength() == expected.length && Arrays.equals(body.readAllBytes(), expected), "Resource pack HTTP length and body");
            } finally {
                connection.disconnect();
            }

            final HttpURLConnection head = (HttpURLConnection) new URL(baseUrl).openConnection();
            head.setRequestMethod("HEAD");
            head.setConnectTimeout(5000);
            head.setReadTimeout(5000);
            try {
                require(head.getResponseCode() == 200 && head.getContentLength() == expected.length, "Resource pack HTTP HEAD returns 200 with Content-Length");
            } finally {
                head.disconnect();
            }

            final HttpURLConnection missing = (HttpURLConnection) new URL("http://127.0.0.1:" + address.getPort() + "/?token=" + UUID.randomUUID()).openConnection();
            missing.setConnectTimeout(5000);
            missing.setReadTimeout(5000);
            try {
                require(missing.getResponseCode() == 404, "Unknown resource pack token returns 404");
            } finally {
                missing.disconnect();
            }

            final HttpURLConnection post = (HttpURLConnection) new URL(baseUrl).openConnection();
            post.setRequestMethod("POST");
            post.setConnectTimeout(5000);
            post.setReadTimeout(5000);
            try {
                require(post.getResponseCode() == 405, "POST to resource pack HTTP server returns 405");
            } finally {
                post.disconnect();
            }

            require(wildcardServer.getUrl().startsWith("http://127.0.0.1:"), "Wildcard 0.0.0.0 bind resolves to loopback URL");
        } finally {
            channel.finishAndReleaseAll();
            server.stop();
            wildcardServer.stop();
        }
    }

    private static void verifyPackDownloadAndConversion() throws Exception {
        // 1. Java 26.3 pack.mcmeta compatibility (version 97)
        final Content consent = new ZipContent(ResourcePackRewriter.consentPack());
        final JsonObject consentMeta = consent.getJson("pack.mcmeta").getAsJsonObject("pack");
        require(consentMeta.get("min_format").getAsInt() <= 97 && consentMeta.get("max_format").getAsInt() >= 97, "Consent pack.mcmeta supports Java 26.3 pack format 97");

        // 2. Multi-chunk download + uppercase UUID_version key + raw/hex SHA-256 verification
        final UUID packUuid = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        final InMemoryContent sample = new InMemoryContent();
        sample.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","version":[1,2,3],"name":"ChunkTest"}}
            """);
        sample.putString("texts/en_US.lang", "tile.stone.name=Chunked Stone\n");
        final byte[] zipBytes = sample.toZip();
        final byte[] rawSha256 = MessageDigest.getInstance("SHA-256").digest(zipBytes);
        final byte[] hexSha256 = HexFormat.of().formatHex(rawSha256).getBytes(StandardCharsets.US_ASCII);
        final long chunkSize = Math.max(1L, (zipBytes.length + 2L) / 3L);

        final ResourcePackDownloadTracker tracker = new ResourcePackDownloadTracker();
        final String upperWireKey = packUuid.toString().toUpperCase(Locale.ROOT) + "_1.2.3";
        final ResourcePackDownloadTracker.Download download = tracker.add(upperWireKey, zipBytes.length, chunkSize, hexSha256);
        require(tracker.get(packUuid.toString().toLowerCase(Locale.ROOT)) == download, "Download lookup matches case-insensitive UUID prefix");
        ResourcePack assembled = null;
        for (int i = 0; i < download.receivedChunks().length; i++) {
            require(download.nextPendingChunk() == i, "Sequential nextPendingChunk tracks chunk " + i);
            final int start = (int) (i * chunkSize);
            final int end = (int) Math.min(zipBytes.length, start + chunkSize);
            assembled = download.processDataChunk(i, Arrays.copyOfRange(zipBytes, start, end));
        }
        require(assembled != null && assembled.id().equals(packUuid) && download.nextPendingChunk() == -1L, "Multi-chunk pack reassembled and verified against 64-byte hex SHA-256");

        final ResourcePackDownloadTracker.Download rawDownload = tracker.add(upperWireKey, zipBytes.length, zipBytes.length, rawSha256);
        final ResourcePack rawAssembled = rawDownload.processDataChunk(0L, zipBytes);
        require(rawAssembled != null && rawAssembled.id().equals(packUuid), "Single-chunk pack verified against 32-byte raw SHA-256");

        // 3. CDN HTTP downloader: redirect + gzip Content-Encoding + chunked transfer (no Content-Length)
        final byte[] payload = "viabedrock-cdn-test-payload-0123456789".getBytes(StandardCharsets.UTF_8);
        final ByteArrayOutputStream gzipOut = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(gzipOut)) {
            gzip.write(payload);
        }
        final byte[] gzipBytes = gzipOut.toByteArray();
        final HttpServer cdnServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        cdnServer.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/gzip");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        cdnServer.createContext("/gzip", exchange -> {
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, 0); // chunked, no Content-Length
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(gzipBytes);
            }
        });
        cdnServer.createContext("/chunked", exchange -> {
            exchange.sendResponseHeaders(200, 0); // chunked, no Content-Length
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        cdnServer.start();
        try {
            final int cdnPort = cdnServer.getAddress().getPort();
            final byte[] redirectedGzip = new BedrockPackDownloader(new URL("http://127.0.0.1:" + cdnPort + "/redirect")).download();
            require(Arrays.equals(redirectedGzip, payload), "CDN downloader follows 302 redirect and transparently decompresses gzip chunked response");
            final byte[] chunkedPlain = new BedrockPackDownloader(new URL("http://127.0.0.1:" + cdnPort + "/chunked")).download();
            require(Arrays.equals(chunkedPlain, payload), "CDN downloader handles chunked response without Content-Length");
        } finally {
            cdnServer.stop(0);
        }

        // 4. Unwrap __MACOSX + BOM/JSONC manifest + .lang comment containing '=' + encrypted root & subpack contents.json
        final InMemoryContent messy = new InMemoryContent();
        messy.putString("__MACOSX/pack/._manifest.json", "mac-metadata");
        messy.putString("wrapper/pack/manifest.json", ((char) 0xFEFF) + "// line comment\n/* block */\n{\"format_version\":2,\"header\":{\"uuid\":\"12345678-1234-1234-1234-1234567890ab\",\"version\":[1,0,0],\"name\":\"Messy\",},}");
        messy.putString("wrapper/pack/texts/en_US.lang", "## header = comment\ntile.stone.name=Custom Stone\t## inline = note\n");
        final byte[] rootKey = "0123456789abcdef".getBytes(StandardCharsets.ISO_8859_1);
        final byte[] fileKey = "fedcba9876543210".getBytes(StandardCharsets.ISO_8859_1);
        messy.put("wrapper/pack/contents.json", encryptContentsFile("12345678-1234-1234-1234-1234567890ab", rootKey,
            "{\"content\":[{\"path\":\"texts/en_US.lang\",\"key\":\"\"},{\"path\":\"textures/secret.txt\",\"key\":\"fedcba9876543210\"}]}"));
        messy.put("wrapper/pack/textures/secret.txt", aesCfb8Encrypt(fileKey, "root-secret".getBytes(StandardCharsets.UTF_8)));
        messy.put("wrapper/pack/subpacks/hd/contents.json", encryptContentsFile("12345678-1234-1234-1234-1234567890ab", rootKey,
            "{\"content\":[{\"path\":\"textures/secret.txt\",\"key\":\"fedcba9876543210\"}]}"));
        messy.put("wrapper/pack/subpacks/hd/textures/secret.txt", aesCfb8Encrypt(fileKey, "subpack-secret".getBytes(StandardCharsets.UTF_8)));

        final ResourcePack messyPack = new ResourcePack(new ZipContent(messy.toZip()));
        require(messyPack.isContentEncrypted(), "Encrypted pack detected after unwrapping nested directory");
        messyPack.decryptContent(rootKey, "");
        require("root-secret".equals(messyPack.content().getString("textures/secret.txt")), "Root encrypted file decrypted with empty expectedContentId and empty per-file key skipped");
        require("subpack-secret".equals(messyPack.selectSubpack("hd").content().getString("textures/secret.txt")), "Subpack encrypted contents.json decrypted cleanly");

        final ResourcePackStorage messyStorage = new ResourcePackStorage(List.of(messyPack));
        require("Custom Stone".equals(messyStorage.getTexts().get("tile.stone.name")), "TextDefinitions handles ## comments containing '=' without crashing");

        // 5. Conversion resilience (corrupt PNG + invalid JSON), 128x128 glyph ascent <= height, and pure-Java TGA decode
        final InMemoryContent convertPack = new InMemoryContent();
        convertPack.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"22345678-1234-1234-1234-1234567890ab","version":[1,0,0],"name":"ConvertTest"}}
            """);
        convertPack.put("textures/items/broken.png", new byte[] {1, 2, 3, 4, 5});
        convertPack.putString("models/entity/broken.geo.json", "{not valid json");
        final BufferedImage smallGlyph = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        smallGlyph.setRGB(0, 0, 0xFFFFFFFF);
        convertPack.putPngImage("font/glyph_E0.png", smallGlyph);
        convertPack.put("textures/test.tga", createUncompressedTga2x2(0xFF, 0x11, 0x22, 0x33));

        final BufferedImage decodedTga = convertPack.getImage("textures/test.tga").getImage();
        require(decodedTga != null && decodedTga.getWidth() == 2 && decodedTga.getHeight() == 2 && (decodedTga.getRGB(0, 0) & 0x00FFFFFF) == 0x112233, "Pure-Java TGA decoder reads uncompressed 32-bit TGA");

        final Content javaOut = ResourcePackRewriter.bedrockToJava(new ResourcePackStorage(List.of(new ResourcePack(convertPack))));
        final JsonObject outMeta = javaOut.getJson("pack.mcmeta").getAsJsonObject("pack");
        require(outMeta.get("min_format").getAsInt() <= 97 && outMeta.get("max_format").getAsInt() >= 97, "Converted Java pack.mcmeta supports Java 26.3 pack format 97");
        final JsonArray providers = javaOut.getJson("assets/minecraft/font/default.json").getAsJsonArray("providers");
        boolean foundGlyphE0 = false;
        for (int i = 0; i < providers.size(); i++) {
            final JsonObject provider = providers.get(i).getAsJsonObject();
            if ("viabedrock:font/glyph_e0.png".equals(provider.get("file").getAsString())) {
                foundGlyphE0 = true;
                require(provider.get("ascent").getAsInt() <= provider.get("height").getAsInt(), "128x128 glyph sheet clamps ascent <= height");
            }
        }
        require(foundGlyphE0, "Valid glyph_E0.png converted despite corrupt PNG and invalid JSON in same pack");
    }

    private static void verifyInventoryCraftingAndChests() throws Exception {
        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        final List<ByteBuf> sentToServer = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient, sentToServer);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(user);
            pipeline.add(bedrockProtocol);
            user.getProtocolInfo().setServerState(State.PLAY);
            user.getProtocolInfo().setClientState(State.PLAY);

            final GameSessionStorage session = new GameSessionStorage(user);
            session.setBedrockVanillaVersion(new Semver(ProtocolConstants.BEDROCK_VERSION_NAME));
            session.setInventoryServerAuthoritative(true);
            user.put(session);
            user.put(new BlockStateRewriter(new BlockProperties[0], false));
            user.put(new ItemRewriter(user, new ItemEntry[] {
                new ItemEntry("minecraft:oak_log", 10, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:oak_planks", 20, false, ItemVersion.Legacy, null)
            }));
            user.put(new InventoryTransactionRewriter(user));
            user.put(new ResourcePackStorage(List.of()));

            final EntityTracker entityTracker = new EntityTracker(user);
            user.put(entityTracker);
            final PlayerAbilities abilities = new PlayerAbilities(1L, (byte) 0, (byte) 0, Map.of());
            final ClientPlayerEntity player = new ClientPlayerEntity(user, 100L, UUID.randomUUID(), abilities);
            entityTracker.addEntity(player, false);

            final InventoryTracker inventoryTracker = new InventoryTracker(user);
            user.put(inventoryTracker);
            final InventoryRequestTracker requestTracker = new InventoryRequestTracker(user);
            user.put(requestTracker);
            final CraftingDataTracker craftingTracker = new CraftingDataTracker(user);
            user.put(craftingTracker);

            final BedrockItem planksResult = new BedrockItem(20, (short) 0, (byte) 4);
            final ShapelessRecipe planksRecipe = new ShapelessRecipe(
                "minecraft:oak_planks", UUID.randomUUID(), "crafting_table", 0,
                List.of(new ItemDescriptor.DefaultDescriptor(10, -1)), List.of(planksResult)
            );
            craftingTracker.updateCraftingDataList(List.of(new CraftingDataStorage(RecipeType.SHAPELESS, 501, planksRecipe)), true);

            // 1. Immediate 2x2 inventory crafting click WITHOUT prior CONTAINER_OPEN(0)
            final BedrockItem logs = new BedrockItem(10, (short) 0, (byte) 4);
            logs.setNetId(77);
            inventoryTracker.getInventoryContainer().setItem(9, logs);
            require(inventoryTracker.getCurrentContainer() == null, "Inventory starts closed on Bedrock side");

            sendServerboundClick(user, 0, 9, 0, ContainerInput.PICKUP);
            sendServerboundClick(user, 0, 1, 1, ContainerInput.PICKUP);
            require(inventoryTracker.isPendingInventoryOpen(), "Container 0 click marks inventory open pending");
            require(!sentToServer.isEmpty() && readVarIntId(sentToServer.get(0)) == ServerboundBedrockPackets.INTERACT.getId(), "First container 0 click sends INTERACT(OpenInventory)");
            require(sentToClient.isEmpty(), "Pending container 0 clicks do not resync-snap Java client");

            // Deliver Bedrock CONTAINER_OPEN(INVENTORY) -> queued clicks replay immediately!
            sendBedrockContainerOpen(user, (byte) 0, ContainerType.INVENTORY, new BlockPosition(0, 64, 0), -1L);
            require(inventoryTracker.getCurrentContainer() != null && inventoryTracker.getCurrentContainer().type() == ContainerType.INVENTORY, "CONTAINER_OPEN(INVENTORY) opens player inventory");
            require(inventoryTracker.getHudContainer().getItem(0).amount() == 4, "First queued click picked up 4 logs onto cursor");

            // Complete first request so second queued click runs
            final int firstReqId = -3;
            requestTracker.finishRequest(firstReqId, true);
            require(inventoryTracker.getHudContainer().getItem(28).identifier() == 10 && inventoryTracker.getHudContainer().getItem(28).amount() == 1, "Second queued click placed 1 oak_log in 2x2 grid slot 28");
            require(inventoryTracker.getHudContainer().getItem(50).identifier() == 20 && inventoryTracker.getHudContainer().getItem(50).amount() == 4, "2x2 grid preview refreshed to 4 oak_planks");
            requestTracker.finishRequest(-5, true);

            // 2. Drag-crafting (QUICK_CRAFT stages 0/1/2) does NOT emit resync mid-drag
            sentToClient.forEach(ByteBuf::release);
            sentToClient.clear();
            sendServerboundClick(user, 0, -999, 4, ContainerInput.QUICK_CRAFT); // right-drag start
            sendServerboundClick(user, 0, 2, 5, ContainerInput.QUICK_CRAFT); // add grid slot 2
            sendServerboundClick(user, 0, 3, 5, ContainerInput.QUICK_CRAFT); // add grid slot 3
            require(sentToClient.isEmpty(), "Mid-drag QUICK_CRAFT stages 0/1 must not resync Java inventory");
            sendServerboundClick(user, 0, -999, 6, ContainerInput.QUICK_CRAFT); // finish drag
            require(inventoryTracker.getHudContainer().getItem(29).identifier() == 10 && inventoryTracker.getHudContainer().getItem(30).identifier() == 10, "Completed drag placed items into 2x2 crafting slots");
            requestTracker.finishRequest(-7, true);

            // Close inventory cleanly and verify local-inventory fallback + local close
            inventoryTracker.setCurrentContainerClosed(false);
            inventoryTracker.openLocalInventory();
            require(inventoryTracker.isLocalInventoryOpen() && !inventoryTracker.hasServerContainerOpen(), "Local inventory fallback opens without marking server container open");
            require(inventoryTracker.handleClientContainerClose((byte) 0) == null && inventoryTracker.getCurrentContainer() == null, "Closing local inventory does not emit serverbound CONTAINER_CLOSE");

            // 3. CraftingGrid.placeRecipe with useMaxItems=true coalesces multi-item placements
            final BedrockItem fourLogs = new BedrockItem(10, (short) 0, (byte) 4);
            fourLogs.setNetId(88);
            inventoryTracker.getInventoryContainer().clearItems();
            inventoryTracker.getInventoryContainer().setItem(9, fourLogs);
            inventoryTracker.getHudContainer().clearCraftingSlots();
            sentToServer.forEach(ByteBuf::release);
            sentToServer.clear();
            final boolean placed = CraftingGrid.placeRecipe(user, inventoryTracker.getHudContainer(), 2, 0, craftingTracker.getRecipeByNetworkId(501), true);
            require(placed && inventoryTracker.getHudContainer().getItem(28).amount() == 4 && inventoryTracker.getInventoryContainer().getItem(9).isEmpty(), "CraftingGrid.placeRecipe(useMaxItems=true) coalesces 4 logs into grid slot 28");
            requestTracker.finishRequest(-9, true);

            // 4. CubeCraft / custom-server chest scenarios (entity chest, minecart chest, virtual chest, same-ID reopen, stale close, client-ack close, tick)
            sendBedrockContainerOpen(user, (byte) 5, ContainerType.CONTAINER, new BlockPosition(0, 0, 0), 999L);
            require(inventoryTracker.getCurrentContainer() instanceof ChestContainer && inventoryTracker.getCurrentContainer().containerId() == 5, "Entity-backed chest at (0,0,0) opens");
            inventoryTracker.tick();
            require(inventoryTracker.getCurrentContainer() != null && inventoryTracker.getCurrentContainer().containerId() == 5, "InventoryTracker.tick() does NOT insta-close entity-backed chest");

            sendBedrockContainerOpen(user, (byte) 6, ContainerType.MINECART_CHEST, new BlockPosition(0, 0, 0), 1000L);
            require(inventoryTracker.getCurrentContainer() instanceof ChestContainer && inventoryTracker.getCurrentContainer().containerId() == 6, "Minecart chest opens cleanly while another chest is open");
            inventoryTracker.tick();
            require(inventoryTracker.getCurrentContainer() != null && inventoryTracker.getCurrentContainer().containerId() == 6, "InventoryTracker.tick() does NOT insta-close minecart chest");

            sentToServer.forEach(ByteBuf::release);
            sentToServer.clear();
            sendBedrockContainerOpen(user, (byte) 6, ContainerType.CONTAINER, new BlockPosition(10, 80, 10), -1L);
            require(inventoryTracker.getCurrentContainer() != null && inventoryTracker.getCurrentContainer().containerId() == 6, "Same-ID virtual chest reopen succeeds");
            require(sentToServer.isEmpty(), "Same-ID chest reopen does NOT send CONTAINER_CLOSE(-1)");
            inventoryTracker.tick();
            require(inventoryTracker.getCurrentContainer() != null && inventoryTracker.getCurrentContainer().containerId() == 6, "InventoryTracker.tick() does NOT insta-close virtual chest");

            // Stale server CONTAINER_CLOSE for old container 5 must be ignored
            sentToClient.forEach(ByteBuf::release);
            sentToClient.clear();
            sendBedrockContainerClose(user, (byte) 5, ContainerType.CONTAINER, true);
            require(inventoryTracker.getCurrentContainer() != null && inventoryTracker.getCurrentContainer().containerId() == 6, "Stale CONTAINER_CLOSE for old chest ID does not close new chest");
            require(sentToClient.isEmpty(), "Stale CONTAINER_CLOSE is cancelled toward Java");

            // Client-initiated close ack (serverInitiated=false) must be cancelled toward Java
            final Byte closeBedrockId = inventoryTracker.handleClientContainerClose((byte) 6);
            require(closeBedrockId != null && closeBedrockId == 6 && inventoryTracker.getPendingCloseContainer() != null, "Client close marks chest pending close");
            sendBedrockContainerClose(user, (byte) 6, ContainerType.NONE, false);
            require(inventoryTracker.getPendingCloseContainer() == null && sentToClient.isEmpty(), "Client-ack CONTAINER_CLOSE(serverInitiated=false) clears pending close without forwarding Java CONTAINER_CLOSE");

            // Dimension-change close when pendingCloseContainer != null && currentContainer == null must not NPE
            sendBedrockContainerOpen(user, (byte) 7, ContainerType.CONTAINER, new BlockPosition(10, 80, 10), -1L);
            inventoryTracker.handleClientContainerClose((byte) 7);
            require(inventoryTracker.getPendingCloseContainer() != null && inventoryTracker.getCurrentContainer() == null, "Chest 7 pending close");
            inventoryTracker.setCurrentContainerClosed(true);
            require(inventoryTracker.getPendingCloseContainer() == null, "setCurrentContainerClosed(true) handles null currentContainer without NPE");

            // 5. CrafterContainer null position + CombinedHotbarAndInventoryContainer alias + InventoryActionData deep copy
            final CrafterContainer crafter = new CrafterContainer(user, (byte) 8, null, null);
            require(crafter.getFullContainerName(0).name() == ContainerEnumName.CrafterLevelEntityContainer, "CrafterContainer initializes safely with null position and uses CrafterLevelEntityContainer");
            require(inventoryTracker.getContainerFromName(new FullContainerName(ContainerEnumName.CombinedHotbarAndInventoryContainer, null), 0) == inventoryTracker.getInventoryContainer(), "CombinedHotbarAndInventoryContainer resolves to InventoryContainer");
            final BedrockItem mutableItem = new BedrockItem(10, (short) 0, (byte) 5);
            final InventoryActionData actionData = new InventoryActionData(new InventorySource(null, 0, null), 0, mutableItem, mutableItem);
            mutableItem.setAmount(1);
            require(actionData.fromItem().amount() == 5 && actionData.toItem().amount() == 5, "InventoryActionData deep-copies fromItem and toItem");
        } finally {
            sentToClient.forEach(ByteBuf::release);
            sentToServer.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyProtocol2225AndGameplayFixes() throws Exception {
        // 1. ActorDataIds 139..143 shift & unknown packet 338 (CAMERA_SPLINE)
        require(ActorDataIds.getByValue(139) == ActorDataIds.ARROW_SHOOTER_ID, "ActorDataIds 139 is ARROW_SHOOTER_ID");
        require(ActorDataIds.getByValue(140) == ActorDataIds.FIREWORK_DIRECTION, "ActorDataIds 140 is FIREWORK_DIRECTION");
        require(ActorDataIds.getByValue(141) == ActorDataIds.FIREWORK_SHOOTER_ID, "ActorDataIds 141 is FIREWORK_SHOOTER_ID");
        require(ActorDataIds.getByValue(142) == ActorDataIds.RESERVED_139, "ActorDataIds 142 is RESERVED_139");
        require(ActorDataIds.getByValue(143) == ActorDataIds.NAMEPLATE_RENDER_DISTANCE_MAX, "ActorDataIds 143 is NAMEPLATE_RENDER_DISTANCE_MAX");
        require(ClientboundBedrockPackets.getPacket(338) == ClientboundBedrockPackets.CAMERA_SPLINE, "Packet ID 338 maps to CAMERA_SPLINE");

        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        final List<ByteBuf> sentToServer = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient, sentToServer);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(user);
            pipeline.add(bedrockProtocol);

            // 2. Pre-START_GAME CONFIGURATION state packets accepted cleanly
            user.getProtocolInfo().setServerState(State.CONFIGURATION);
            user.getProtocolInfo().setClientState(State.CONFIGURATION);
            for (ClientboundBedrockPackets configPacket : new ClientboundBedrockPackets[] {
                ClientboundBedrockPackets.CAMERA_SPLINE,
                ClientboundBedrockPackets.SYNC_WORLD_CLOCKS,
                ClientboundBedrockPackets.JIGSAW_STRUCTURE_DATA,
                ClientboundBedrockPackets.VOXEL_SHAPES,
                ClientboundBedrockPackets.LEVEL_EVENT_GENERIC
            }) {
                final ByteBuf empty = Unpooled.buffer();
                try {
                    transformClientbound(bedrockProtocol, user, State.CONFIGURATION, configPacket, empty);
                } finally {
                    empty.release();
                }
            }

            // Switch to PLAY state for gameplay packet tests
            user.getProtocolInfo().setServerState(State.PLAY);
            user.getProtocolInfo().setClientState(State.PLAY);
            final GameSessionStorage session = new GameSessionStorage(user);
            session.setBedrockVanillaVersion(new Semver(ProtocolConstants.BEDROCK_VERSION_NAME));
            session.setInventoryServerAuthoritative(true);
            user.put(session);
            user.put(new BlockStateRewriter(new BlockProperties[0], false));
            user.put(new ItemRewriter(user, new ItemEntry[0]));
            user.put(new InventoryTransactionRewriter(user));
            user.put(new ResourcePackStorage(List.of()));
            user.put(new ClientSettingsStorage("en_US", 4, 0, true, (short) 0x7F, 1, false, true, 0));
            user.put(new ChunkTracker(user, Dimension.OVERWORLD));
            user.put(new InventoryTracker(user));
            user.put(new ScoreboardTracker());

            final EntityTracker entityTracker = new EntityTracker(user);
            user.put(entityTracker);
            final PlayerAbilities abilities = new PlayerAbilities(1L, (byte) 0, (byte) 0, Map.of());
            final ClientPlayerEntity player = new ClientPlayerEntity(user, 100L, UUID.randomUUID(), abilities);
            entityTracker.addEntity(player, false);

            // 3. EntityTracker duplicate-uniqueId replacement keeps the new entity
            final Entity firstMob = entityTracker.addEntity(50L, 500L, "minecraft:pig", EntityTypes26_3.PIG);
            final Entity replacedMob = entityTracker.addEntity(50L, 501L, "minecraft:pig", EntityTypes26_3.PIG);
            require(firstMob != replacedMob && entityTracker.getEntityByUid(50L) == replacedMob && entityTracker.getEntityByRid(501L) == replacedMob, "Duplicate uniqueId replacement retains new entity in EntityTracker");

            // 4. TRANSFER with sparse GatheringJoinInfo optionals consumes all bytes cleanly
            final ByteBuf transferBuf = Unpooled.buffer();
            try {
                BedrockTypes.STRING.write(transferBuf, "play.example.net");
                BedrockTypes.UNSIGNED_SHORT_LE.write(transferBuf, 19132);
                transferBuf.writeBoolean(false); // reloadWorld
                transferBuf.writeBoolean(true); // has gatheringJoinInfo
                BedrockTypes.UUID.write(transferBuf, UUID.randomUUID()); // experienceId
                BedrockTypes.STRING.write(transferBuf, "Experience"); // experienceName
                transferBuf.writeBoolean(false); // has worldId
                transferBuf.writeBoolean(false); // has worldName
                BedrockTypes.STRING.write(transferBuf, "creator"); // creatorId
                transferBuf.writeBoolean(false); // has targetId
                transferBuf.writeBoolean(false); // has scenarioId
                transferBuf.writeBoolean(false); // has serverId
                transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.TRANSFER, transferBuf);
                require(!transferBuf.isReadable(), "TRANSFER with sparse GatheringJoinInfo consumes all bytes");
            } finally {
                transferBuf.release();
            }

            // 5. Virtual BOSS_EVENT (synthetic ID not in EntityTracker) add + color 7 -> White + remove
            final ByteBuf bossAdd = Unpooled.buffer();
            try {
                BedrockTypes.VAR_LONG.write(bossAdd, 77777L); // synthetic entity id
                bossAdd.writeByte(BossEventUpdateType.Add.getValue());
                BedrockTypes.STRING.write(bossAdd, "CubeCraft Lobby");
                BedrockTypes.STRING.write(bossAdd, "CubeCraft Lobby");
                BedrockTypes.FLOAT_LE.write(bossAdd, 0.75F);
                bossAdd.writeByte(7); // Bedrock white
                bossAdd.writeByte(0); // overlay
                final PacketWrapperImpl bossWrapper = new PacketWrapperImpl(ClientboundBedrockPackets.BOSS_EVENT.getId(), bossAdd, user);
                bedrockProtocol.transform(Direction.CLIENTBOUND, State.PLAY, bossWrapper);
                require(!bossAdd.isReadable(), "Virtual BOSS_EVENT Add consumed all bytes");
                require(bossWrapper.getPacketType() == ClientboundPackets26_3.BOSS_EVENT, "Virtual BOSS_EVENT transforms to Java BOSS_EVENT");
                require(bossWrapper.get(Types.VAR_INT, 1) == 6, "Bedrock boss bar color 7 maps to Java White (6)");
                require(user.get(ScoreboardTracker.class).hasVirtualBossBar(77777L), "Virtual boss bar tracked in ScoreboardTracker");
            } finally {
                bossAdd.release();
            }

            // 6. SET_SCORE Remove without objective clears across objectives and continues subsequent entries
            final ScoreboardTracker scoreboard = user.get(ScoreboardTracker.class);
            scoreboard.addObjective("objA", new ScoreboardObjective("objA", ObjectiveSortOrder.Descending));
            scoreboard.addObjective("objB", new ScoreboardObjective("objB", ObjectiveSortOrder.Descending));
            scoreboard.getObjective("objA").addEntry(user, 10L, new ScoreboardEntry(1, IdentityDefinition_Type.FakePlayer, null, "Line1"));
            scoreboard.getObjective("objB").addEntry(user, 20L, new ScoreboardEntry(2, IdentityDefinition_Type.FakePlayer, null, "Line2"));
            final ByteBuf scoreBuf = Unpooled.buffer();
            try {
                BedrockTypes.UNSIGNED_VAR_INT.write(scoreBuf, 2); // 2 entries in one packet
                // Entry 1: Remove 10L without objective name
                BedrockTypes.UNSIGNED_VAR_INT.write(scoreBuf, ScorePacketEntryAction.Remove.getValue());
                BedrockTypes.STRING.write(scoreBuf, "remove");
                BedrockTypes.VAR_LONG.write(scoreBuf, 10L);
                scoreBuf.writeBoolean(false); // no objectiveName
                // Entry 2: Remove 20L with objectiveName "objB"
                BedrockTypes.UNSIGNED_VAR_INT.write(scoreBuf, ScorePacketEntryAction.Remove.getValue());
                BedrockTypes.STRING.write(scoreBuf, "remove");
                BedrockTypes.VAR_LONG.write(scoreBuf, 20L);
                scoreBuf.writeBoolean(true);
                BedrockTypes.STRING.write(scoreBuf, "objB");
                transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.SET_SCORE, scoreBuf);
                require(!scoreBuf.isReadable(), "SET_SCORE consumed all entries");
                require(scoreboard.getObjective("objA").getEntry(10L) == null && scoreboard.getObjective("objB").getEntry(20L) == null, "SET_SCORE Remove without objective clears entry and continues to subsequent entries");
            } finally {
                scoreBuf.release();
            }

            // 7. Offhand USE_ITEM_ON does not send serverbound transaction
            sentToServer.forEach(ByteBuf::release);
            sentToServer.clear();
            final ByteBuf offhandUse = Unpooled.buffer();
            try {
                Types.VAR_INT.writePrimitive(offhandUse, InteractionHand.OFF_HAND.ordinal());
                Types.BLOCK_POSITION1_14.write(offhandUse, new BlockPosition(0, 64, 0));
                offhandUse.writeByte(1);
                offhandUse.writeFloat(0.5F);
                offhandUse.writeFloat(1.0F);
                offhandUse.writeFloat(0.5F);
                offhandUse.writeBoolean(false);
                offhandUse.writeBoolean(false);
                Types.VAR_INT.writePrimitive(offhandUse, 1);
                transformServerbound(bedrockProtocol, user, State.PLAY, ServerboundPackets26_3.USE_ITEM_ON, offhandUse);
                require(sentToServer.isEmpty(), "Offhand USE_ITEM_ON does not emit Bedrock interaction transaction");
            } finally {
                offhandUse.release();
            }
        } finally {
            sentToClient.forEach(ByteBuf::release);
            sentToServer.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
        }

        // 8. BlobDb.save() with pending queued writes flushes without deadlocking
        final Path tempDir = Files.createTempDirectory("viabedrock-blobdb-test");
        try {
            final byte[] blobData = "blob-payload-test".getBytes(StandardCharsets.UTF_8);
            try (BlobDb db = new BlobDb(tempDir.toFile())) {
                db.queuePut(123456789L, blobData);
                db.save();
                require(db.contains(123456789L) && Arrays.equals(db.get(123456789L), blobData), "BlobDb.save() flushes pending writes without deadlock");
            }
            try (BlobDb reopened = new BlobDb(tempDir.toFile())) {
                require(reopened.contains(123456789L) && Arrays.equals(reopened.get(123456789L), blobData), "BlobDb persists flushed pending writes across reopen");
            }
        } finally {
            Files.deleteIfExists(tempDir.resolve("index.bdbi"));
            Files.deleteIfExists(tempDir.resolve("data.bdbd"));
            Files.deleteIfExists(tempDir);
        }
    }

    private static void verifyRound2PackParity() throws Exception {
        // 1. ResourcePackStack dependency ordering keeps base pack below dependent while preserving precedence
        final InMemoryContent baseContent = new InMemoryContent();
        baseContent.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"10000000-0000-0000-0000-000000000001","version":[1,0,0],"name":"Base"}}
            """);
        final InMemoryContent depContent = new InMemoryContent();
        depContent.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"10000000-0000-0000-0000-000000000002","version":[1,0,0],"name":"Dep"},
             "dependencies":[{"uuid":"10000000-0000-0000-0000-000000000001","version":{"major":1,"minor":0,"patch":0}}]}
            """);
        final ResourcePack basePack = new ResourcePack(baseContent);
        final ResourcePack depPack = new ResourcePack(depContent);
        require(depPack.dependencies().size() == 1 && "1.0.0".equals(depPack.dependencies().get(0).version()), "Semver object dependency version parsed");
        final List<ResourcePack> ordered = ResourcePackStack.orderTopToBottom(List.of(basePack, depPack));
        require(ordered.get(0) == depPack && ordered.get(1) == basePack, "ResourcePackStack places dependent above its base dependency");

        // 2. Empty RESOURCE_PACKS_INFO skips CONSENT_ID prompt and replies DownloadingFinished
        final EmbeddedChannel cfgChannel = new EmbeddedChannel();
        final List<ByteBuf> cfgToClient = new ArrayList<>();
        final List<ByteBuf> cfgToServer = new ArrayList<>();
        try {
            final UserConnectionImpl cfgUser = new CapturingUserConnection(cfgChannel, cfgToClient, cfgToServer);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(cfgUser);
            pipeline.add(bedrockProtocol);
            cfgUser.getProtocolInfo().setServerState(State.CONFIGURATION);
            cfgUser.getProtocolInfo().setClientState(State.CONFIGURATION);
            cfgUser.getProtocolInfo().setProtocolVersion(ProtocolConstants.JAVA_VERSION);
            final ByteBuf emptyInfo = Unpooled.buffer();
            try {
                emptyInfo.writeBoolean(false); // required
                emptyInfo.writeBoolean(false); // hasAddons
                emptyInfo.writeBoolean(false); // hasScripts
                emptyInfo.writeBoolean(false); // forceDisableVibrantVisuals
                BedrockTypes.UUID.write(emptyInfo, new UUID(0L, 0L)); // world template uuid
                BedrockTypes.STRING.write(emptyInfo, ""); // world template version
                BedrockTypes.UNSIGNED_VAR_INT.write(emptyInfo, 0); // 0 packs
                transformClientbound(bedrockProtocol, cfgUser, State.CONFIGURATION, ClientboundBedrockPackets.RESOURCE_PACKS_INFO, emptyInfo);
                require(cfgToClient.isEmpty(), "Empty RESOURCE_PACKS_INFO skips Java CONSENT_ID push");
                require(cfgToServer.size() == 1 && readVarIntId(cfgToServer.get(0)) == ServerboundBedrockPackets.RESOURCE_PACK_CLIENT_RESPONSE.getId(), "Empty RESOURCE_PACKS_INFO immediately answers server");
            } finally {
                emptyInfo.release();
            }
        } finally {
            cfgToClient.forEach(ByteBuf::release);
            cfgToServer.forEach(ByteBuf::release);
            cfgChannel.finishAndReleaseAll();
        }

        // 3. ConvertedResourcePackCache disk cache miss -> hit restores converterData Float & convertedSounds + serves via ChunkedFile
        final InMemoryContent soundAndAttachable = new InMemoryContent();
        soundAndAttachable.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"33333333-4444-5555-6666-777777777777","version":[1,0,0],"name":"CacheTest"}}
            """);
        soundAndAttachable.putString("sounds/sound_definitions.json", """
            {"sound_definitions":{"cache.ding":{"category":"ambient","sounds":["sounds/ding"]}}}
            """);
        soundAndAttachable.put("sounds/ding.ogg", new byte[] {79, 103, 103, 83});
        final ResourcePackStorage coldStorage = new ResourcePackStorage(List.of(new ResourcePack(soundAndAttachable)));
        coldStorage.getConverterData().put("ce_custom_scale", 1.75F);
        coldStorage.getConverterData().put("ca_custom_bow_default", true);
        coldStorage.getConverterData().put("model_missing_custom", "missing_geo");
        final Path cacheDir = Files.createTempDirectory("viabedrock-packcache-test");
        final ResourcePackHttpServer httpServer = new ResourcePackHttpServer(new InetSocketAddress("127.0.0.1", 0));
        final EmbeddedChannel httpChan = new EmbeddedChannel();
        try {
            final ConvertedResourcePackCache diskCache = new ConvertedResourcePackCache(cacheDir, ViaBedrockConfig.PackCacheMode.DISK);
            try {
                final ConvertedResourcePackCache.Pack coldPack = diskCache.prepare(coldStorage).get();
                require(coldPack.path() != null && Files.isRegularFile(coldPack.path()), "Disk cache persists converted ZIP archive");
            } finally {
                diskCache.stop();
            }

            // Re-open fresh ConvertedResourcePackCache instance to prove real disk index reload!
            final ConvertedResourcePackCache warmCache = new ConvertedResourcePackCache(cacheDir, ViaBedrockConfig.PackCacheMode.DISK);
            final ResourcePackStorage warmStorage = new ResourcePackStorage(List.of(new ResourcePack(soundAndAttachable)));
            try {
                final ConvertedResourcePackCache.Pack warmPack = warmCache.prepare(warmStorage).get();
                require(warmStorage.getConverterData().get("ce_custom_scale") instanceof Float f && Math.abs(f - 1.75F) < 0.001F, "Disk cache hit restores ce_*_scale as Float");
                require(Boolean.TRUE.equals(warmStorage.getConverterData().get("ca_custom_bow_default")), "Disk cache hit restores ca_* attachable readiness");
                require("missing_geo".equals(warmStorage.getConverterData().get("model_missing_custom")), "Disk cache hit restores model_missing_* entry");
                require(warmStorage.getConvertedSounds().containsKey("cache.ding"), "Disk cache hit restores convertedSounds");

                final String token = httpServer.addPack(new UserConnectionImpl(httpChan, true), warmPack).toString();
                final int port = ((InetSocketAddress) httpServer.getChannel().localAddress()).getPort();
                final HttpURLConnection get = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/?token=" + token).openConnection();
                get.setConnectTimeout(5000);
                get.setReadTimeout(5000);
                try (var body = get.getInputStream()) {
                    require(get.getResponseCode() == 200 && body.readAllBytes().length == warmPack.size(), "ResourcePackHttpServer serves disk-cached Pack via ChunkedFile");
                } finally {
                    get.disconnect();
                }
            } finally {
                warmCache.stop();
            }
        } finally {
            httpChan.finishAndReleaseAll();
            httpServer.stop();
            try (var walk = Files.walk(cacheDir)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (final Exception ignored) {
                    }
                });
            }
        }

        // 4. Layered EntityDefinitions description merge & CustomAttachableResourceRewriter "default" + bow fallback
        final InMemoryContent lowerLayer = new InMemoryContent();
        lowerLayer.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"44444444-1111-1111-1111-111111111111","version":[1,0,0],"name":"Lower"}}
            """);
        lowerLayer.putString("entity/custom.entity.json", """
            {"format_version":"1.10.0","minecraft:client_entity":{"description":{"identifier":"test:mob","materials":{"default":"entity_alphatest"},"textures":{"default":"textures/entity/mob"}}}}
            """);
        final InMemoryContent upperLayer = new InMemoryContent();
        upperLayer.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"44444444-2222-2222-2222-222222222222","version":[1,0,0],"name":"Upper"}}
            """);
        upperLayer.putString("entity/custom.entity.json", """
            {"format_version":"1.10.0","minecraft:client_entity":{"description":{"identifier":"test:mob","geometry":{"default":"geometry.mob"}}}}
            """);
        upperLayer.putString("attachables/custom_bow.json", """
            {"format_version":"1.10.0","minecraft:attachable":{"description":{"identifier":"test:custom_bow","materials":{"default":"entity_alphatest"},"textures":{"default":"textures/items/custom_bow"},"geometry":{"default":"geometry.custom_bow"}}}}
            """);
        upperLayer.putPngImage("textures/items/custom_bow.png", new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB));
        upperLayer.putString("models/entity/custom_bow.geo.json", """
            {"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.custom_bow","texture_width":16,"texture_height":16},"bones":[{"name":"root","cubes":[{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0]}]}]}]}
            """);
        final ResourcePackStorage layeredStorage = new ResourcePackStorage(List.of(new ResourcePack(upperLayer), new ResourcePack(lowerLayer)));
        final EntityDefinitions.EntityDefinition mergedEntity = layeredStorage.getEntities().get("test:mob");
        require(mergedEntity != null && "textures/entity/mob".equals(mergedEntity.entityData().getTextures().get("default")) && "geometry.mob".equals(mergedEntity.entityData().getGeometries().get("default")), "EntityDefinitions deep-merges description across pack layers");
        require(layeredStorage.getAttachables().attachables().get("test:custom_bow") != null, "AttachableDefinitions loaded custom_bow");
        final List<Content> attachableOut = new ArrayList<>();
        new CustomAttachableResourceRewriter().submitTasks(layeredStorage, task -> attachableOut.add(task.get()));
        require(Boolean.TRUE.equals(layeredStorage.getConverterData().get("ca_test:custom_bow_default")), "CustomAttachableResourceRewriter populates ca_<id>_default key");
    }

    private static void verifyRound2InventoryParity() throws Exception {
        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        final List<ByteBuf> sentToServer = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient, sentToServer);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(user);
            pipeline.add(bedrockProtocol);
            user.getProtocolInfo().setServerState(State.PLAY);
            user.getProtocolInfo().setClientState(State.PLAY);
            user.getProtocolInfo().setUsername("BookTester");

            final GameSessionStorage session = new GameSessionStorage(user);
            session.setBedrockVanillaVersion(new Semver(ProtocolConstants.BEDROCK_VERSION_NAME));
            session.setInventoryServerAuthoritative(true);
            user.put(session);
            user.put(new BlockStateRewriter(new BlockProperties[0], false));
            user.put(new ItemRewriter(user, new ItemEntry[] {
                new ItemEntry("minecraft:blaze_powder", 10, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:nether_wart", 11, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:potion", 12, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:bundle", 13, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:stone", 14, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:writable_book", 15, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:saddle", 16, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:diamond_horse_armor", 17, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:banner", 18, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:white_dye", 19, false, ItemVersion.Legacy, null)
            }));
            user.put(new InventoryTransactionRewriter(user));
            user.put(new ResourcePackStorage(List.of()));

            final EntityTracker entityTracker = new EntityTracker(user);
            user.put(entityTracker);
            final ClientPlayerEntity player = new ClientPlayerEntity(user, 100L, UUID.randomUUID(), new PlayerAbilities(1L, (byte) 0, (byte) 0, Map.of()));
            entityTracker.addEntity(player, false);

            final InventoryTracker inventoryTracker = new InventoryTracker(user);
            user.put(inventoryTracker);
            final InventoryRequestTracker requestTracker = new InventoryRequestTracker(user);
            user.put(requestTracker);

            // 1. BrewingStandContainer.getJavaItems() remaps Bedrock slots 0..4 -> Java 3,0,1,2,4
            final BrewingStandContainer brewing = new BrewingStandContainer(user, (byte) 3, null, new BlockPosition(0, 64, 0));
            brewing.setItem(0, new BedrockItem(11, (short) 0, (byte) 1)); // ingredient -> java 3
            brewing.setItem(1, new BedrockItem(12, (short) 0, (byte) 1)); // bottle -> java 0
            brewing.setItem(4, new BedrockItem(10, (short) 0, (byte) 2)); // fuel -> java 4
            final Item[] brewingJava = brewing.getJavaItems();
            require(brewingJava.length == 5 && !brewingJava[3].isEmpty() && !brewingJava[0].isEmpty() && brewingJava[4].amount() == 2 && brewingJava[1].isEmpty(), "BrewingStandContainer.getJavaItems() remaps Bedrock slots to Java positions");

            // 2. CubeCraft menu swap unblocks InventoryRequestTracker without waiting 5s
            sendBedrockContainerOpen(user, (byte) 10, ContainerType.CONTAINER, new BlockPosition(0, 0, 0), 500L);
            final BedrockItem stone = new BedrockItem(14, (short) 0, (byte) 5);
            stone.setNetId(21);
            inventoryTracker.getCurrentContainer().setItem(0, stone);
            sendServerboundClick(user, 10, 0, 0, ContainerInput.PICKUP);
            require(requestTracker.hasRequest(-3), "Click on Chest 10 registered pending request");
            sendBedrockContainerOpen(user, (byte) 11, ContainerType.CONTAINER, new BlockPosition(0, 0, 0), 501L);
            require(!requestTracker.hasRequest(-3) && !requestTracker.hasQueuedClicks(), "Opening Chest 11 clears stale pending requests and queued clicks from Chest 10");

            // 3. BundleContainer out-of-order setItems + insert/extract
            final CompoundTag bundleTag = new CompoundTag();
            bundleTag.putInt("bundle_id", 77);
            final BedrockItem bundleItem = new BedrockItem(13, (short) 0, (byte) 1, bundleTag);
            bundleItem.setNetId(31);
            inventoryTracker.getInventoryContainer().setItem(9, bundleItem);
            final BundleContainer bundle = (BundleContainer) inventoryTracker.getContainerClientbound((byte) 125, new FullContainerName(ContainerEnumName.DynamicContainer, 77), bundleItem);
            final BedrockItem existingInBundle = new BedrockItem(14, (short) 0, (byte) 2);
            existingInBundle.setNetId(30);
            require(bundle != null && bundle.setItem(0, existingInBundle), "BundleContainer accepts items");
            final BedrockItem toInsert = new BedrockItem(14, (short) 0, (byte) 3);
            toInsert.setNetId(32);
            inventoryTracker.getInventoryContainer().setItem(10, toInsert);
            final List<ItemStackRequestAction> insertActions = bundle.insert(inventoryTracker.getInventoryContainer(), 10);
            require(!insertActions.isEmpty() && inventoryTracker.getInventoryContainer().getItem(10).isEmpty(), "BundleContainer.insert builds actions and moves stack into bundle");

            // 4. EDIT_BOOK (0057) updates pages and emits BOOK_EDIT replace/add packets
            final CompoundTag bookTag = new CompoundTag();
            final ListTag<CompoundTag> initialPages = new ListTag<>(CompoundTag.class);
            final CompoundTag page0 = new CompoundTag();
            page0.putString("text", "Old");
            initialPages.add(page0);
            bookTag.put("pages", initialPages);
            final BedrockItem writableBook = new BedrockItem(15, (short) 0, (byte) 1, bookTag);
            inventoryTracker.getInventoryContainer().setItem(0, writableBook);
            sentToServer.forEach(ByteBuf::release);
            sentToServer.clear();
            final ByteBuf editBookBuf = Unpooled.buffer();
            try {
                Types.VAR_INT.writePrimitive(editBookBuf, 0); // slot 0
                Types.VAR_INT.writePrimitive(editBookBuf, 2); // 2 pages
                Types.STRING.write(editBookBuf, "Page One");
                Types.STRING.write(editBookBuf, "Page Two");
                editBookBuf.writeBoolean(false); // not signing (no AuthData required)
                transformServerbound(bedrockProtocol, user, State.PLAY, ServerboundPackets26_3.EDIT_BOOK, editBookBuf);
                require(sentToServer.size() == 2 && readVarIntId(sentToServer.get(0)) == ServerboundBedrockPackets.BOOK_EDIT.getId(), "EDIT_BOOK emits BOOK_EDIT replace and add packets");
                final ListTag<CompoundTag> updatedPages = writableBook.tag().getListTag("pages", CompoundTag.class);
                require(updatedPages != null && updatedPages.size() == 2 && "Page One".equals(updatedPages.get(0).getString("text", "")) && "Page Two".equals(updatedPages.get(1).getString("text", "")), "EDIT_BOOK updates local pages NBT tag");
            } finally {
                editBookBuf.release();
            }

            // 5. Workstations & entity containers: HorseContainer, LecternContainer, LoomContainer, CartographyContainer, MerchantContainer
            final Entity horseEntity = entityTracker.addEntity(90L, 900L, "minecraft:horse", EntityTypes26_3.HORSE);
            final HorseContainer horseContainer = HorseContainer.create(user, (byte) 12, horseEntity, null);
            require(horseContainer != null && horseContainer.canPlaceItem(0, new BedrockItem(16), 1) && !horseContainer.canPlaceItem(0, new BedrockItem(14), 1), "HorseContainer validates saddle placement");

            final CompoundTag lecternTag = new CompoundTag();
            lecternTag.putInt("page", 2);
            lecternTag.putInt("totalPages", 10);
            final LecternContainer lectern = new LecternContainer(user, (byte) 13, null, new BlockPosition(0, 64, 0), lecternTag);
            require(lectern.bedrockSlot(0) == 0 && LecternContainer.pageAfterButton(2, 2, 10) == 3, "LecternContainer tracks Bedrock page navigation");

            final LoomContainer loom = new LoomContainer(user, (byte) 14, null, new BlockPosition(0, 64, 0));
            require(loom.bedrockSlot(3) == 50 && loom.getFullContainerName(50).name() == ContainerEnumName.LoomResultPreviewContainer, "LoomContainer maps result slot 3 -> 50");

            final CartographyContainer cartography = new CartographyContainer(user, (byte) 15, null, new BlockPosition(0, 64, 0));
            require(cartography.bedrockSlot(2) == 50 && cartography.getFullContainerName(50).name() == ContainerEnumName.CartographyResultPreviewContainer, "CartographyContainer maps result slot 2 -> 50");

            final MerchantContainer merchant = new MerchantContainer(user, (byte) 16, null, 901L, true, false, 0, List.of(
                new TradeOffer(1, 0, new TradeOffer.Ingredient(new BedrockItem(14, (short) 0, (byte) 1), false, 1), null, new BedrockItem(10, (short) 0, (byte) 1), 0, 10, 0)
            ));
            require(merchant.bedrockSlot(2) == 50 && merchant.getFullContainerName(4).name() == ContainerEnumName.Trade2Ingredient1Container, "MerchantContainer maps Trade2 slot names and output 50");
        } finally {
            sentToClient.forEach(ByteBuf::release);
            sentToServer.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyStackAnvilPorts(final UserConnectionImpl user, final EntityTracker entities, final ClientPlayerEntity player) throws Exception {
        final var playerInventory = user.get(InventoryTracker.class).getInventoryContainer();
        player.setUsingItem(true);
        final ByteBuf hotbar = Unpooled.buffer();
        try {
            BedrockTypes.UNSIGNED_VAR_INT.write(hotbar, 4);
            hotbar.writeByte(ContainerID.CONTAINER_ID_INVENTORY.getValue());
            hotbar.writeBoolean(true);
            transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.PLAYER_HOTBAR, hotbar);
            require(playerInventory.getSelectedHotbarSlot() == 4 && !player.isUsingItem(), "Server hotbar selection updates outgoing item use and ends use of the old slot");
        } finally {
            hotbar.release();
        }

        final PlayerEntity remote = entities.addEntity(new PlayerEntity(user, 101L, entities.getNextJavaEntityId(),
            UUID.randomUUID(), new PlayerAbilities(2L, (byte) 0, (byte) 0, Map.of())), false);
        remote.setJavaPosition(new Position3f(30F, 64F, 12F));
        remote.setRotation(new Position3f(20F, 30F, 40F));
        final ByteBuf delta = Unpooled.buffer();
        try {
            BedrockTypes.UNSIGNED_VAR_LONG.write(delta, remote.runtimeId());
            delta.writeBoolean(false); // x absent
            delta.writeBoolean(true).writeFloatLE(70F);
            delta.writeBoolean(true).writeFloatLE(10F);
            delta.writeZero(7); // rotation fields and movement flags absent
            BedrockTypes.UNSIGNED_VAR_LONG.write(delta, 0L);
            transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.MOVE_ENTITY_DELTA, delta);
            require(remote.position().equals(new Position3f(0F, 70F, 10F)) && remote.rotation().equals(Position3f.ZERO),
                "Sparse remote actor movement has its own coordinate and rotation history");
        } finally {
            delta.release();
        }

        final BlockPosition deathPosition = new BlockPosition(-20, 65, 32);
        player.updateEntityData(new EntityData[]{
            new EntityData(ActorDataIds.PLAYER_LAST_DEATH_POS.getValue(), EntityDataTypesBedrock.BLOCK_POSITION, deathPosition),
            new EntityData(ActorDataIds.PLAYER_LAST_DEATH_DIMENSION.getValue(), EntityDataTypesBedrock.INT, 1),
            new EntityData(ActorDataIds.PLAYER_HAS_DIED.getValue(), EntityDataTypesBedrock.BYTE, (byte) 1)
        }, new ArrayList<>());
        require(player.lastDeathLocation() != null && "minecraft:the_nether".equals(player.lastDeathLocation().dimension())
            && player.lastDeathLocation().x() == deathPosition.x(), "Recovery compass retains the Bedrock last death position and dimension");
        player.updateEntityData(new EntityData[]{
            new EntityData(ActorDataIds.PLAYER_HAS_DIED.getValue(), EntityDataTypesBedrock.BYTE, (byte) 0)
        }, new ArrayList<>());
        require(player.lastDeathLocation() == null, "Clearing PLAYER_HAS_DIED clears the recovery compass target");

        final ByteBuf trims = Unpooled.buffer();
        try {
            BedrockTypes.UNSIGNED_VAR_INT.write(trims, 1);
            BedrockTypes.STRING.write(trims, "minecraft:sentry_armor_trim_smithing_template");
            BedrockTypes.STRING.write(trims, "sentry");
            BedrockTypes.UNSIGNED_VAR_INT.write(trims, 1);
            BedrockTypes.STRING.write(trims, "quartz");
            BedrockTypes.STRING.write(trims, "§h");
            BedrockTypes.STRING.write(trims, "minecraft:quartz");
            transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.TRIM_DATA, trims);

            final TrimDataStorage trimData = user.get(TrimDataStorage.class);
            require(!trims.isReadable() && trimData.contains("minecraft:quartz", "minecraft:sentry"), "TRIM_DATA retains the material and pattern in native order");
            final ItemRewriter rewriter = user.get(ItemRewriter.class);
            final CompoundTag armor = new CompoundTag();
            armor.putString("Name", "minecraft:diamond_helmet");
            armor.putByte("Count", (byte) 1);
            final CompoundTag itemTag = new CompoundTag();
            final CompoundTag trim = new CompoundTag();
            trim.putString("Material", "quartz");
            trim.putString("Pattern", "sentry");
            itemTag.put("Trim", trim);
            armor.put("tag", itemTag);
            final Item item = rewriter.javaItemStack(armor);
            require(item != null && item.dataContainer().getData(StructuredDataKey.TRIM26_3) != null,
                "Known Bedrock armor trim becomes a Java trim component");
        } finally {
            trims.release();
        }

        final PositionTrackingStorage tracking = user.get(PositionTrackingStorage.class);
        final int handle = 42;
        tracking.tracker(handle);
        final CompoundTag target = new CompoundTag();
        target.putByte("version", (byte) 1);
        target.putInt("dim", 1);
        target.put("pos", new ListTag<>(List.of(new IntTag(4), new IntTag(71), new IntTag(-8))));
        final ByteBuf broadcast = Unpooled.buffer();
        try {
            broadcast.writeByte(PositionTrackingDBServerBroadcastPacketPayload_Action.Update.getValue());
            BedrockTypes.VAR_INT.write(broadcast, handle);
            BedrockTypes.NETWORK_TAG.write(broadcast, target);
            transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.POSITION_TRACKING_DB_SERVER_BROADCAST, broadcast);
            require(!broadcast.isReadable() && tracking.tracker(handle).position() != null
                && tracking.tracker(handle).position().z() == -8, "Lodestone broadcast resolves the queried compass target");
        } finally {
            broadcast.release();
        }
    }

    private static void verifyRound2ProtocolAndWorldParity() throws Exception {
        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        final List<ByteBuf> sentToServer = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient, sentToServer);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(user);
            pipeline.add(bedrockProtocol);
            user.getProtocolInfo().setServerState(State.PLAY);
            user.getProtocolInfo().setClientState(State.PLAY);

            final GameSessionStorage session = new GameSessionStorage(user);
            session.setBedrockVanillaVersion(new Semver(ProtocolConstants.BEDROCK_VERSION_NAME));
            user.put(session);
            user.put(new BlockStateRewriter(new BlockProperties[0], false));
            user.put(new ItemRewriter(user, new ItemEntry[]{
                new ItemEntry("minecraft:diamond_helmet", 1, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:oak_log", 10, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:oak_planks", 20, false, ItemVersion.Legacy, null)
            }));
            user.put(new InventoryTransactionRewriter(user));
            user.put(new ResourcePackStorage(List.of()));
            user.put(new ClientSettingsStorage("en_US", 4, 0, true, (short) 0x7F, 1, false, true, 0));
            final ChunkTracker chunkTracker = new ChunkTracker(user, Dimension.OVERWORLD);
            user.put(chunkTracker);
            user.put(new MapTracker(user));

            final EntityTracker entityTracker = new EntityTracker(user);
            user.put(entityTracker);
            final ClientPlayerEntity player = new ClientPlayerEntity(user, 100L, UUID.randomUUID(), new PlayerAbilities(1L, (byte) 0, (byte) 0, Map.of()));
            entityTracker.addEntity(player, false);

            verifyStackAnvilPorts(user, entityTracker, player);
            session.setInventoryServerAuthoritative(true);
            verifyLobbyPackets(user, entityTracker, player, sentToServer);

            // BDS can send subchunk edits before the pending section has received any palettes.
            final BlockPosition pendingBlock = new BlockPosition(1, 64, 1);
            chunkTracker.createChunk(0, 0, 0);
            final ByteBuf edits = Unpooled.buffer();
            try {
                BedrockTypes.BLOCK_POSITION.write(edits, pendingBlock);
                BedrockTypes.BLOCK_CHANGE_ENTRY_ARRAY.write(edits, new BlockChangeEntry[]{
                    new BlockChangeEntry(pendingBlock, chunkTracker.getBlockState(pendingBlock), 0, 0L, 0)
                });
                BedrockTypes.BLOCK_CHANGE_ENTRY_ARRAY.write(edits, new BlockChangeEntry[0]);
                transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.UPDATE_SUB_CHUNK_BLOCKS, edits);
                require(!edits.isReadable() && chunkTracker.getJavaBlockState(pendingBlock) == ProtocolConstants.JAVA_AIR_ID,
                    "Subchunk edits queue safely until the section's initial palette arrives");
            } finally {
                edits.release();
            }

            // 1. BoatEntity eyeOffset and +/-90 degree yaw mapping
            final BoatEntity boat = (BoatEntity) entityTracker.addEntity(200L, 2000L, "minecraft:boat", EntityTypes26_3.OAK_BOAT);
            boat.setRotation(new Position3f(0F, 90F, 90F));
            require(Math.abs(boat.eyeOffset() - 0.375F) < 0.0001F, "BoatEntity uses 0.375F Bedrock hull eyeOffset");
            require(Math.abs(boat.javaRotation().y()) < 0.01F, "BoatEntity converts Bedrock yaw 90 -> Java yaw 0");
            boat.setJavaRotation(new Position3f(0F, 45F, 45F));
            require(Math.abs(boat.rotation().y() - 135F) < 0.01F, "BoatEntity setJavaRotation converts Java yaw +90 to Bedrock yaw");

            // 2. ChunkRadiusNegotiation clamping & acknowledgment
            final ChunkRadiusNegotiation radiusNegotiation = new ChunkRadiusNegotiation(user);
            require(radiusNegotiation.updateRequest(1) == 2 && radiusNegotiation.updateRequest(128) <= ProtocolConstants.BEDROCK_REQUEST_CHUNK_RADIUS_MAX_RADIUS, "ChunkRadiusNegotiation clamps radius within protocol bounds");
            radiusNegotiation.acknowledge();
            radiusNegotiation.markSpawned();
            radiusNegotiation.onRemove();

            // 3. MAP_ITEM_DATA + JavaMapPaletteUtil
            final short[] convertedPalette = JavaMapPaletteUtil.convertToJavaPalette(new int[] {0x00000000, 0xFF00FF00});
            require(convertedPalette[0] == 0 && convertedPalette[1] != 0, "JavaMapPaletteUtil maps transparent pixels to 0 and opaque pixels to Java map colors");
            final ByteBuf mapBuf = Unpooled.buffer();
            try {
                BedrockTypes.VAR_LONG.write(mapBuf, 42L); // bedrock map id
                mapBuf.writeByte(0); // overworld
                mapBuf.writeBoolean(true); // locked
                BedrockTypes.BLOCK_POSITION.write(mapBuf, new BlockPosition(0, 64, 0));
                mapBuf.writeBoolean(false); // creation map ids
                mapBuf.writeBoolean(true); // has scale
                mapBuf.writeByte(1); // scale
                mapBuf.writeBoolean(false); // tracked actors
                mapBuf.writeBoolean(false); // decorations
                mapBuf.writeBoolean(true); // width
                BedrockTypes.VAR_INT.write(mapBuf, 1);
                mapBuf.writeBoolean(true); // height
                BedrockTypes.VAR_INT.write(mapBuf, 1);
                mapBuf.writeBoolean(true); // startX
                BedrockTypes.VAR_INT.write(mapBuf, 0);
                mapBuf.writeBoolean(true); // startY
                BedrockTypes.VAR_INT.write(mapBuf, 0);
                mapBuf.writeBoolean(true); // colors
                BedrockTypes.UNSIGNED_VAR_INT.write(mapBuf, 1);
                BedrockTypes.UNSIGNED_INT_LE.write(mapBuf, 0xFF208020L);
                final PacketWrapperImpl mapWrapper = new PacketWrapperImpl(ClientboundBedrockPackets.MAP_ITEM_DATA.getId(), mapBuf, user);
                bedrockProtocol.transform(Direction.CLIENTBOUND, State.PLAY, mapWrapper);
                require(!mapBuf.isReadable() && mapWrapper.getPacketType() == ClientboundPackets26_3.MAP_ITEM_DATA, "MAP_ITEM_DATA transforms cleanly and consumes all bytes");
                require(user.get(MapTracker.class).mapData(42L) != null && user.get(MapTracker.class).mapData(42L).locked(), "MapTracker stores updated map metadata");
            } finally {
                mapBuf.release();
            }

            // 4. SHOW_CREDITS start -> sets showingCredits and sends WIN_GAME
            sentToClient.forEach(ByteBuf::release);
            sentToClient.clear();
            final ByteBuf creditsBuf = Unpooled.buffer();
            try {
                BedrockTypes.UNSIGNED_VAR_LONG.write(creditsBuf, player.runtimeId());
                BedrockTypes.VAR_INT.write(creditsBuf, 0); // start credits
                transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.SHOW_CREDITS, creditsBuf);
                require(player.showingCredits() && !sentToClient.isEmpty(), "SHOW_CREDITS start updates showingCredits and emits Java WIN_GAME");
            } finally {
                creditsBuf.release();
            }

            // 5. MOB_EFFECT Remove for unmapped effect ID cancels cleanly without error
            final ByteBuf effectBuf = Unpooled.buffer();
            try {
                BedrockTypes.UNSIGNED_VAR_LONG.write(effectBuf, player.runtimeId());
                effectBuf.writeByte(3); // Remove
                BedrockTypes.VAR_INT.write(effectBuf, 99999); // unmapped effect id
                BedrockTypes.VAR_INT.write(effectBuf, 0); // amplifier
                effectBuf.writeBoolean(false); // particles
                BedrockTypes.VAR_INT.write(effectBuf, 0); // duration
                BedrockTypes.UNSIGNED_VAR_LONG.write(effectBuf, 0L); // tick
                effectBuf.writeBoolean(false); // ambient
                transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.MOB_EFFECT, effectBuf);
                require(!effectBuf.isReadable(), "MOB_EFFECT Remove for unmapped effect consumes all bytes cleanly");
            } finally {
                effectBuf.release();
            }
        } finally {
            sentToClient.forEach(ByteBuf::release);
            sentToServer.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
        }
    }

    private static void verifyRound3PackMaterialization() throws Exception {
        final Path cacheDir = Files.createTempDirectory("viabedrock-materialize-test-");
        final ResourcePackHttpServer server = new ResourcePackHttpServer(new InetSocketAddress("127.0.0.1", 0));
        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient);
            final byte[] packBytes = new byte[] {80, 75, 5, 6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
            final String expectedSha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(packBytes));
            final UUID token = server.addPack(user, packBytes);
            final URL packUrl = new URL(server.getUrl() + "?token=" + token);

            final Optional<Path> first = server.materializeLocalPack(packUrl, cacheDir, expectedSha1, packBytes.length);
            require(first.isPresent() && Files.isRegularFile(first.get()) && Arrays.equals(Files.readAllBytes(first.get()), packBytes),
                "materializeLocalPack writes matching SHA-1 pack bytes inside maxBytes");

            final Optional<Path> second = server.materializeLocalPack(packUrl, cacheDir, expectedSha1, packBytes.length);
            require(second.isPresent() && second.get().equals(first.get()), "materializeLocalPack hits cached SHA-1 target on repeat");

            final URL wrongPortUrl = new URL("http://127.0.0.1:65432/?token=" + token);
            final URL unknownTokenUrl = new URL(server.getUrl() + "?token=" + UUID.randomUUID());
            require(server.materializeLocalPack(wrongPortUrl, cacheDir, expectedSha1, packBytes.length).isEmpty()
                && server.materializeLocalPack(unknownTokenUrl, cacheDir, expectedSha1, packBytes.length).isEmpty(),
                "materializeLocalPack ignores foreign URLs and unknown tokens");

            boolean caughtSize = false;
            try {
                server.materializeLocalPack(packUrl, cacheDir, expectedSha1, packBytes.length - 1);
            } catch (final IOException expected) {
                caughtSize = true;
            }
            require(caughtSize, "materializeLocalPack enforces maxBytes limit");

            boolean caughtHash = false;
            try {
                server.materializeLocalPack(packUrl, cacheDir, "0000000000000000000000000000000000000000", packBytes.length);
            } catch (final IOException expected) {
                caughtHash = true;
            }
            require(new ResourcePackLoadStateTracker(user, new ResourcePackLoadStateTracker.Info[0]).loadedFuture().isDone(),
                "Empty ResourcePackLoadStateTracker completes loadedFuture immediately for zero-pack servers");
            require(caughtHash, "materializeLocalPack rejects SHA-1 hash mismatches");
        } finally {
            server.stop();
            sentToClient.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
            Files.walk(cacheDir).sorted((a, b) -> b.compareTo(a)).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (final IOException ignored) {
                }
            });
        }
    }

    private static void verifyRound4BlockStateAndPalette() {
        final Map<BlockState, Integer> javaStates = BedrockProtocol.MAPPINGS.getJavaBlockStates();
        final int coarseDirtId = javaStates.get(new BlockState("minecraft", "coarse_dirt", Map.of()));

        // 1. CustomBlockStates: missing menu_category + 2225 IntTag minecraft:connection + placement_direction (16-way)
        final CompoundTag nonSolidProps = new CompoundTag();
        final CompoundTag vanillaData = new CompoundTag();
        vanillaData.putString("block_archetype", "bush_block");
        nonSolidProps.put("vanilla_block_data", vanillaData);
        final CompoundTag components = new CompoundTag();
        final CompoundTag collisionBox = new CompoundTag();
        collisionBox.putBoolean("enabled", false);
        components.put("minecraft:collision_box", collisionBox);
        final CompoundTag lightEmission = new CompoundTag();
        lightEmission.putByte("emission", (byte) 15);
        components.put("minecraft:light_emission", lightEmission);
        nonSolidProps.put("components", components);

        final ListTag<CompoundTag> traits = new ListTag<>(CompoundTag.class);
        final CompoundTag connectionTrait = new CompoundTag();
        connectionTrait.putString("name", "minecraft:connection");
        connectionTrait.put("enabled_states", new IntTag(1)); // cardinal connections
        traits.add(connectionTrait);
        final CompoundTag directionTrait = new CompoundTag();
        directionTrait.putString("name", "minecraft:placement_direction");
        final CompoundTag dirStates = new CompoundTag();
        dirStates.putBoolean("minecraft:cardinal_direction", true);
        directionTrait.put("enabled_states", dirStates);
        traits.add(directionTrait);
        nonSolidProps.put("traits", traits);

        final List<CompoundTag> expanded = CustomBlockStates.expand(nonSolidProps);
        require(expanded.size() == 64 && expanded.get(0).contains("minecraft:connection_north") && expanded.get(0).contains("minecraft:cardinal_direction"),
            "CustomBlockStates expands 2225 IntTag connection and cardinal traits without menu_category");

        // 2. GeyserBuiltInBlocks & CustomBlockFallbackResolver via BlockStateRewriter
        final CompoundTag geyserObsidianProps = new CompoundTag();
        final CompoundTag geyserVanillaData = new CompoundTag();
        geyVanillaDataPut(geyserVanillaData);
        geyserObsidianProps.put("vanilla_block_data", geyserVanillaData);
        final BlockProperties[] definitions = new BlockProperties[] {
            new BlockProperties("geyser_custom:obsidian", geyserObsidianProps),
            new BlockProperties("custom:glow_bush", nonSolidProps)
        };
        final BlockStateRewriter hashedRewriter = new BlockStateRewriter(definitions, true);
        final int geyserObsidianId = hashedRewriter.bedrockId(new BlockState("geyser_custom", "obsidian", Map.of()));
        final int expectedObsidianJavaId = javaStates.get(new BlockState("minecraft", "obsidian", Map.of()));
        require(geyserObsidianId != -1 && hashedRewriter.javaId(geyserObsidianId) == expectedObsidianJavaId,
            "GeyserBuiltInBlocks maps geyser_custom:obsidian to exact minecraft:obsidian Java state");

        final int customBushId = hashedRewriter.bedrockId(new BlockState("custom", "glow_bush", Map.of(
            "minecraft:connection_north", "0", "minecraft:connection_east", "0", "minecraft:connection_south", "0", "minecraft:connection_west", "0",
            "minecraft:cardinal_direction", "north"
        )));
        final int resolvedBushJavaId = hashedRewriter.javaId(customBushId);
        final BlockState resolvedBushJavaState = BedrockProtocol.MAPPINGS.getJavaBlockStates().inverse().get(resolvedBushJavaId);
        require(customBushId != -1 && resolvedBushJavaId != coarseDirtId
            && resolvedBushJavaState != null && !"note_block".equals(resolvedBushJavaState.identifier()),
            "CustomBlockFallbackResolver avoids coarse_dirt and note_block for non-solid custom blocks");

        // 3. RuntimeBlockPalette: non-hashed 0xFF000000 masking vs hashed collision resolution
        final CompoundTag stateA = new CompoundTag();
        stateA.putString("name", "minecraft:stone");
        stateA.putInt("network_id", 100);
        final CompoundTag stateB = new CompoundTag();
        stateB.putString("name", "minecraft:dirt");
        stateB.putInt("network_id", 100); // intentional collision
        final List<BedrockBlockState> pair = List.of(BedrockBlockState.fromNbt(stateA), BedrockBlockState.fromNbt(stateB));

        final RuntimeBlockPalette nonHashed = new RuntimeBlockPalette(pair, false);
        require(nonHashed.resolveId(0x02000001) == 1 && "dirt".equals(nonHashed.state(0x02000001).identifier()),
            "RuntimeBlockPalette strips non-zero high byte bits when hashedIdentifiers=false");

        final RuntimeBlockPalette hashed = new RuntimeBlockPalette(pair, true);
        require(hashed.resolveId(0x02000001) == 0x02000001 && hashed.state(100) != null && hashed.state(101) != null
            && !hashed.state(100).identifier().equals(hashed.state(101).identifier()),
            "RuntimeBlockPalette skips high-byte masking and linearly probes hash collisions when hashedIdentifiers=true");
    }

    private static void geyVanillaDataPut(final CompoundTag tag) {
        tag.putString("block_archetype", "default");
    }

    private static void verifyRound4InventoryAndMiningParity() throws Exception {
        final EmbeddedChannel channel = new EmbeddedChannel();
        final List<ByteBuf> sentToClient = new ArrayList<>();
        final List<ByteBuf> sentToServer = new ArrayList<>();
        try {
            final UserConnectionImpl user = new CapturingUserConnection(channel, sentToClient, sentToServer);
            final ProtocolPipelineImpl pipeline = new ProtocolPipelineImpl(user);
            pipeline.add(bedrockProtocol);
            user.getProtocolInfo().setServerState(State.PLAY);
            user.getProtocolInfo().setClientState(State.PLAY);

            final GameSessionStorage session = new GameSessionStorage(user);
            session.setBedrockVanillaVersion(new Semver(ProtocolConstants.BEDROCK_VERSION_NAME));
            session.setInventoryServerAuthoritative(true);
            session.setBlockBreakingServerAuthoritative(true);
            user.put(session);
            user.put(new BlockStateRewriter(new BlockProperties[0], false));
            final ItemRewriter itemRewriter = new ItemRewriter(user, new ItemEntry[] {
                new ItemEntry("minecraft:oak_log", 10, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:oak_planks", 20, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:raw_iron", 30, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:iron_ingot", 31, false, ItemVersion.Legacy, null),
                new ItemEntry("minecraft:stone", 40, false, ItemVersion.Legacy, null)
            });
            user.put(itemRewriter);
            user.put(new InventoryTransactionRewriter(user));
            user.put(new ResourcePackStorage(List.of()));
            final ChunkTracker chunkTracker = new ChunkTracker(user, Dimension.OVERWORLD);
            user.put(chunkTracker);

            final EntityTracker entityTracker = new EntityTracker(user);
            user.put(entityTracker);
            final ClientPlayerEntity player = new ClientPlayerEntity(user, 100L, UUID.randomUUID(),
                new PlayerAbilities(1L, (byte) 0, (byte) 0, new HashMap<>()));
            entityTracker.addEntity(player, false);
            player.setInitiallySpawned();
            player.setPosition(new Position3f(0.5F, 64F, 0.5F));

            final CraftingDataTracker craftingTracker = new CraftingDataTracker(user);
            final BedrockItem planksResult = new BedrockItem(20, (short) 0, (byte) 4);
            final ShapelessRecipe planksRecipe = new ShapelessRecipe(
                "minecraft:oak_planks", UUID.randomUUID(), "crafting_table", 0,
                List.of(new ItemDescriptor.DefaultDescriptor(10, -1)), List.of(planksResult)
            );
            craftingTracker.updateCraftingDataList(List.of(new CraftingDataStorage(RecipeType.SHAPELESS, 501, planksRecipe)), true);
            user.put(craftingTracker);

            final InventoryTracker inventoryTracker = new InventoryTracker(user);
            user.put(inventoryTracker);

            // 1. Consecutive crafting: CreatedOutputContainer (slot 50, amount 0) keeps next craft preview instead of clearing to AIR
            final BedrockItem startLogs = new BedrockItem(10, (short) 0, (byte) 4);
            startLogs.setNetId(1);
            inventoryTracker.getInventoryContainer().setItem(0, startLogs);
            sendServerboundClick(user, 0, 1, 0, ContainerInput.PICKUP); // open + pickup 4 oak logs
            sendBedrockContainerOpen(user, (byte) 1, ContainerType.INVENTORY, new BlockPosition(0, 0, 0), player.uniqueId());
            final BedrockItem gridLogs = new BedrockItem(10, (short) 0, (byte) 3);
            gridLogs.setNetId(1);
            inventoryTracker.getHudContainer().setItem(28, gridLogs);
            sentToClient.forEach(ByteBuf::release);
            sentToClient.clear();
            final ByteBuf emptyCreatedSlot = Unpooled.buffer();
            try {
                BedrockTypes.UNSIGNED_VAR_INT.write(emptyCreatedSlot, ContainerID.CONTAINER_ID_PLAYER_ONLY_UI.getValue());
                BedrockTypes.UNSIGNED_VAR_INT.write(emptyCreatedSlot, 50);
                BedrockTypes.OPTIONAL_FULL_CONTAINER_NAME.write(emptyCreatedSlot, new FullContainerName(ContainerEnumName.CreatedOutputContainer, null));
                itemRewriter.optionalNewItemType().write(emptyCreatedSlot, null);
                itemRewriter.newItemType().write(emptyCreatedSlot, BedrockItem.empty());
                transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.INVENTORY_SLOT, emptyCreatedSlot);
                final BedrockItem refreshedPreview = inventoryTracker.getHudContainer().getItem(50);
                require(!refreshedPreview.isEmpty() && refreshedPreview.identifier() == 20 && refreshedPreview.amount() == 4,
                    "INVENTORY_SLOT empty slot 50 refreshes 2x2 craft preview while ingredients remain");
            } finally {
                emptyCreatedSlot.release();
            }

            // 2. Rapid Java CONTAINER_CLOSE(0) -> CONTAINER_CLICK(0) reopen ignores stale Bedrock close echo
            final ByteBuf javaCloseBuf = Unpooled.buffer();
            try {
                Types.VAR_INT.writePrimitive(javaCloseBuf, 0);
                transformServerbound(bedrockProtocol, user, State.PLAY, ServerboundPackets26_3.CONTAINER_CLOSE, javaCloseBuf);
            } finally {
                javaCloseBuf.release();
            }
            sendServerboundClick(user, 0, 1, 0, ContainerInput.PICKUP);
            sendBedrockContainerClose(user, (byte) 1, ContainerType.INVENTORY, false); // stale close from prior close race
            sendBedrockContainerOpen(user, (byte) 2, ContainerType.INVENTORY, new BlockPosition(0, 0, 0), player.uniqueId());
            require(inventoryTracker.getCurrentContainer() != null && inventoryTracker.getCurrentContainer().containerId() == 2,
                "Rapid close/reopen keeps inventory open instead of silently closing");

            // 3. FurnaceContainer output slot 2 rejects non-empty canPlaceItem (blocking SWAP onto non-empty hotbar)
            final FurnaceContainer furnace = new FurnaceContainer(user, (byte) 3, com.viaversion.viaversion.libs.mcstructs.text.TextComponent.of("Furnace"), new BlockPosition(0, 64, 0));
            require(!furnace.canPlaceItem(2, new BedrockItem(30), 1) && furnace.canPlaceItem(2, BedrockItem.empty(), 0),
                "FurnaceContainer rejects placing items into output slot 2");

            // 4. Boar BadPacketB pitch clamping & same-tick double Creative block breaking
            final ByteBuf rotBuf = Unpooled.buffer();
            try {
                rotBuf.writeFloat(550.0F); // unwrapped yaw
                rotBuf.writeFloat(-120.0F); // out-of-range pitch
                rotBuf.writeByte(1); // onGround
                transformServerbound(bedrockProtocol, user, State.PLAY, ServerboundPackets26_3.MOVE_PLAYER_ROT, rotBuf);
                require(player.rotation().x() >= -90.0F && player.rotation().x() <= 90.0F
                    && player.rotation().y() >= -180.0F && player.rotation().y() < 180.0F,
                    "MOVE_PLAYER_ROT wraps yaw and clamps pitch to [-90, 90] for Boar BadPacketB");
            } finally {
                rotBuf.release();
            }

            player.abilities().getOrCreateCacheLayer().setAbility(AbilitiesIndex.Mine, true);
            player.setGameType(GameType.Creative);
            chunkTracker.createChunk(0, 0, 0);
            final int stoneId = user.get(BlockStateRewriter.class).bedrockId(BedrockBlockState.STONE);
            final BlockPosition posA = new BlockPosition(1, 64, 1);
            final BlockPosition posB = new BlockPosition(2, 64, 1);
            chunkTracker.handleBlockChange(posA, 0, stoneId);
            chunkTracker.handleBlockChange(posB, 0, stoneId);
            sendServerboundPlayerAction(user, PlayerActionAction.START_DESTROY_BLOCK, posA, 1, 1);
            sendServerboundPlayerAction(user, PlayerActionAction.START_DESTROY_BLOCK, posB, 1, 2);
            require(player.pendingBlockBreakInteraction() != null && posA.equals(player.pendingBlockBreakInteraction().position()),
                "First same-tick Creative break keeps its PerformItemInteraction intact while second defers");

            final PacketWrapperImpl tick1 = sendClientTickEnd(user);
            require(!tick1.isCancelled() && tick1.getPacketType() == ServerboundBedrockPackets.PLAYER_AUTH_INPUT,
                "First CLIENT_TICK_END transforms into PLAYER_AUTH_INPUT for first Creative break");
            final PacketWrapperImpl tick2 = sendClientTickEnd(user);
            require(!tick2.isCancelled() && tick2.getPacketType() == ServerboundBedrockPackets.PLAYER_AUTH_INPUT
                && player.pendingBlockBreakInteraction() == null && player.authInputBlockActions().isEmpty(),
                "Second CLIENT_TICK_END flushes deferred Creative break cleanly");

            // 5. Survival target switch emits AbortDestroyBlock for previous target
            player.setGameType(GameType.Survival);
            chunkTracker.handleBlockChange(posA, 0, stoneId);
            chunkTracker.handleBlockChange(posB, 0, stoneId);
            sendServerboundPlayerAction(user, PlayerActionAction.START_DESTROY_BLOCK, posA, 1, 3);
            sendServerboundPlayerAction(user, PlayerActionAction.START_DESTROY_BLOCK, posB, 1, 4);
            require(player.authInputBlockActions().stream().anyMatch(a -> a.action() == PlayerActionType.AbortDestroyBlock && posA.equals(a.position()))
                && player.blockBreakingInfo() != null && posB.equals(player.blockBreakingInfo().position()),
                "Survival target switch emits AbortDestroyBlock for previous target before starting next target");
        } finally {
            sentToClient.forEach(ByteBuf::release);
            sentToServer.forEach(ByteBuf::release);
            channel.finishAndReleaseAll();
        }
    }

    private static void sendServerboundPlayerAction(final UserConnectionImpl user, final PlayerActionAction action,
                                                    final BlockPosition position, final int face, final int sequence) throws Exception {
        final ByteBuf buf = Unpooled.buffer();
        try {
            Types.VAR_INT.writePrimitive(buf, action.ordinal());
            Types.BLOCK_POSITION1_14.write(buf, position);
            buf.writeByte(face);
            Types.VAR_INT.writePrimitive(buf, sequence);
            transformServerbound(bedrockProtocol, user, State.PLAY, ServerboundPackets26_3.PLAYER_ACTION, buf);
        } finally {
            buf.release();
        }
    }

    private static PacketWrapperImpl sendClientTickEnd(final UserConnectionImpl user) throws Exception {
        final ByteBuf buf = Unpooled.buffer();
        try {
            final PacketWrapperImpl wrapper = new PacketWrapperImpl(ServerboundPackets26_3.CLIENT_TICK_END.getId(), buf, user);
            try {
                bedrockProtocol.transform(Direction.SERVERBOUND, State.PLAY, wrapper);
            } catch (final CancelException ignored) {
            }
            return wrapper;
        } finally {
            buf.release();
        }
    }

    private static void verifyServerBlockPack() throws Exception {
        final InMemoryContent assets = new InMemoryContent();
        assets.putString("manifest.json", """
            {"format_version":2,"header":{"uuid":"20000000-0000-0000-0000-000000000003","version":[1,0,0],"name":"Blocks"}}
            """);
        assets.putString("textures/terrain_texture.json", """
            {"texture_data":{"parity_cube":{"textures":[{"path":"textures/blocks/parity_cube"}]},
              "parity_top":{"textures":"textures/blocks/parity_top.png"}}}
            """);
        assets.putString("blocks.json", """
            {"parity:legacy_cube":{"textures":{"*":"parity_cube","up":"parity_top"}}}
            """);
        assets.putPngImage("textures/blocks/parity_cube.png", new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB));
        final BufferedImage top = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        top.setRGB(0, 0, 0x2244FF);
        assets.putPngImage("textures/blocks/parity_top.png", top);
        final ResourcePackStorage packs = new ResourcePackStorage(List.of(new ResourcePack(assets)));

        final CompoundTag definition = new CompoundTag();
        definition.put("vanilla_block_data", new CompoundTag());
        definition.put("menu_category", new CompoundTag());
        final CompoundTag components = new CompoundTag();
        final CompoundTag materials = new CompoundTag();
        final CompoundTag material = new CompoundTag();
        material.putString("texture", "parity_cube");
        materials.put("*", material);
        components.put("minecraft:material_instances", materials);
        components.putString("minecraft:geometry", "minecraft:geometry.full_block");
        definition.put("components", components);

        final CompoundTag legacy = definition.copy();
        legacy.getCompoundTag("components").remove("minecraft:material_instances");
        final BlockProperties[] entries = {new BlockProperties("parity:cube", definition), new BlockProperties("parity:legacy_cube", legacy)};
        final BlockStateRewriter blocks = new BlockStateRewriter(entries, true);
        final int bedrockId = blocks.bedrockId(BlockState.fromString("parity:cube"));
        final int legacyBedrockId = blocks.bedrockId(BlockState.fromString("parity:legacy_cube"));
        final int before = blocks.javaId(bedrockId);
        final ServerBlockResourceRewriter.Pack pack = ServerBlockResourceRewriter.compile(packs, entries, blocks.unmappedServerStates());
        require(pack != null && pack.mappings().containsKey(bedrockId), "Server cube resolves its terrain alias to a Java carrier");
        final ZipContent converted = new ZipContent(pack.archive());
        require(converted.contains("assets/minecraft/blockstates/note_block.json")
            && converted.contains("assets/viabedrock/textures/block/server/texture_0.png"), "Server cube pack includes the carrier selector and sprite");
        final Integer legacyCarrier = pack.mappings().get(legacyBedrockId);
        require(legacyCarrier != null, "A legacy block uses its default texture for unspecified faces");
        final var textures = converted.getJson("assets/viabedrock/models/block/server/" + legacyCarrier + ".json").getAsJsonObject("textures");
        require(textures.get("north").equals(textures.get("down")) && !textures.get("up").equals(textures.get("down")),
            "A specific top texture wins over the legacy default");
        final String topPath = textures.get("up").getAsString().substring("viabedrock:".length());
        require((converted.getImage("assets/viabedrock/textures/" + topPath + ".png").getImage().getRGB(0, 0) & 0xFFFFFF) == 0x2244FF,
            "Converted top texture preserves its source pixel color");
        require(blocks.javaId(bedrockId) == before, "Carrier stays inactive before Java loads the pack");
        blocks.applyServerBlockVisuals(pack.mappings());
        require(blocks.javaId(bedrockId) == pack.mappings().get(bedrockId) && blocks.javaId(bedrockId) != before,
            "Accepted server block pack replaces the dirt fallback");
    }

    private static void verifyLobbyPackets(final UserConnectionImpl user, final EntityTracker entities, final ClientPlayerEntity player,
                                           final List<ByteBuf> sentToServer) throws Exception {
        final ByteBuf form = Unpooled.buffer();
        try {
            BedrockTypes.UNSIGNED_VAR_INT.write(form, 10);
            BedrockTypes.STRING.write(form, """
                {"type":"form","title":{"rawtext":[{"text":"Games"}]},"content":"Choose a game","buttons":[
                    {"text":"\t\t\t§bSkyWars\r\n\t§7Solo"},
                    {"text":"\t\t"},
                    {"text":"\t\t","image":{"type":"path","data":"textures/ui/icon_hide_and_seek.png"}}
                ]}
                """);
            final PacketWrapperImpl wrapper = new PacketWrapperImpl(ClientboundBedrockPackets.MODAL_FORM_REQUEST.getId(), form, user);
            bedrockProtocol.transform(Direction.CLIENTBOUND, State.PLAY, wrapper);
            final String dialog = wrapper.get(Types.TRUSTED_COMPOUND_TAG_HOLDER, 0).value().toString();
            require(dialog.contains("Games") && dialog.contains("SkyWars") && dialog.contains("Solo") && dialog.contains("hide and seek")
                && !dialog.contains("\t") && !dialog.contains("Option 2"),
                "Navigator labels render as text and image-only buttons keep their response positions");
        } finally {
            form.release();
        }

        final ByteBuf selection = Unpooled.buffer();
        try {
            Types.STRING.write(selection, "viabedrock:form/10");
            final CompoundTag payload = new CompoundTag();
            payload.putInt("button_id", 2);
            Types.CUSTOM_CLICK_ACTION_TAG.write(selection, payload);
            final PacketWrapperImpl response = new PacketWrapperImpl(ServerboundPackets26_3.CUSTOM_CLICK_ACTION.getId(), selection, user);
            bedrockProtocol.transform(Direction.SERVERBOUND, State.PLAY, response);
            require(response.get(BedrockTypes.UNSIGNED_VAR_INT, 0) == 10 && response.get(BedrockTypes.STRING, 0).strip().equals("2"),
                "The last visible choice sends its original ordinal across a hidden placeholder");
        } finally {
            selection.release();
        }

        final var inventory = user.get(InventoryTracker.class);
        final Entity menuActor = entities.addEntity(551L, 551L, "minecraft:armor_stand", EntityTypes26_3.ARMOR_STAND);
        menuActor.setName("cc_custom*end_introa§cEliminated");
        sendBedrockContainerOpen(user, (byte) 200, ContainerType.CONTAINER, new BlockPosition(0, 64, 0), 551L);
        final ChestContainer firstMenu = (ChestContainer) inventory.getCurrentContainer();
        require(firstMenu.title().asUnformattedString().equals("Eliminated"), "The result screen title omits its layout marker");
        final ChestContainer partial = firstMenu.withSize(44);
        require(partial.ownerId() == 551L && partial.javaSize() == 45 && partial.getJavaItems().length == 45
            && !partial.handleClick(0, (short) 44, (byte) 0, ContainerInput.PICKUP), "A partial row pads the Java screen without introducing a live Bedrock slot");
        entities.removeEntity(menuActor);
        require(inventory.getCurrentContainer() == null, "Removing the menu actor closes only its screen");
        inventory.openContainer(partial);
        inventory.handleServerContainerClose((byte) 200, ContainerType.NONE, false);
        require(inventory.getCurrentContainer() == partial, "A late actor-screen acknowledgement preserves a replacement with the same ID");
        inventory.setCurrentContainerClosed(false);

        final String card = "cc_cardMGE2textures/ui/game_icons/game_compass/skywars_gameicon````§cGAME OVER````\n§7EXP EARNED";
        require(net.raphimc.viabedrock.api.util.BedrockUiText.chatCard(card).equals("§cGAME OVER \n§7EXP EARNED"),
            "Chat retains the result and colors while dropping the authored card image path and filler");

        final Entity npc = entities.addEntity(550L, 550L, "minecraft:npc", EntityTypes26_3.MANNEQUIN);
        npc.setPosition(new Position3f(2F, 64F, 3F));
        final List<EntityData> metadata = new ArrayList<>();
        npc.updateEntityData(new EntityData[]{
            new EntityData(ActorDataIds.NAMETAG_ALWAYS_SHOW.getValue(), EntityDataTypesBedrock.BYTE, (byte) 1),
            new EntityData(ActorDataIds.NAME.getValue(), EntityDataTypesBedrock.STRING, "{\"rawtext\":[{\"text\":\"Game Guide\"}]}")
        }, metadata);
        final int nameIndex = npc.getJavaEntityDataIndex(EntityDataFields.CUSTOM_NAME);
        final int visibleIndex = npc.getJavaEntityDataIndex(EntityDataFields.CUSTOM_NAME_VISIBLE);
        require(metadata.stream().anyMatch(data -> data.id() == nameIndex && data.getValue().toString().contains("Game Guide"))
            && metadata.stream().anyMatch(data -> data.id() == visibleIndex && Boolean.TRUE.equals(data.getValue())),
            "Bedrock NPC display text and visibility become Java name metadata");
        metadata.clear();
        npc.updateEntityData(new EntityData[]{
            new EntityData(ActorDataIds.NAMETAG_ALWAYS_SHOW.getValue(), EntityDataTypesBedrock.BYTE, (byte) 0)
        }, metadata);
        require(metadata.stream().anyMatch(data -> data.id() == visibleIndex && Boolean.FALSE.equals(data.getValue())),
            "A sparse visibility update hides the retained label");

        final ByteBuf combat = Unpooled.buffer();
        try {
            Types.VAR_INT.writePrimitive(combat, npc.javaId());
            final PacketWrapperImpl attack = new PacketWrapperImpl(ServerboundPackets26_3.ATTACK.getId(), combat, user);
            final int firstSwing = sentToServer.size();
            bedrockProtocol.transform(Direction.SERVERBOUND, State.PLAY, attack);
            require(attack.getPacketType() == ServerboundBedrockPackets.INVENTORY_TRANSACTION
                    && attack.get(BedrockTypes.UNSIGNED_VAR_LONG, 0) == npc.runtimeId()
                    && sentToServer.subList(firstSwing, sentToServer.size()).stream().anyMatch(packet -> readVarIntId(packet) == ServerboundBedrockPackets.ANIMATE.getId()),
                "A Java attack sends the real Bedrock actor ID and one attack animation");
            final PacketWrapperImpl paired = new PacketWrapperImpl(ServerboundPackets26_3.PUNCH.getId(), Unpooled.EMPTY_BUFFER, user);
            try {
                bedrockProtocol.transform(Direction.SERVERBOUND, State.PLAY, paired);
            } catch (final CancelException ignored) {
            }
            require(paired.isCancelled(), "The Java punch paired with the attack does not duplicate its animation");
            player.cancelNextSwingPacket();
            player.tick();
            final PacketWrapperImpl next = new PacketWrapperImpl(ServerboundPackets26_3.PUNCH.getId(), Unpooled.EMPTY_BUFFER, user);
            bedrockProtocol.transform(Direction.SERVERBOUND, State.PLAY, next);
            require(next.getPacketType() == ServerboundBedrockPackets.ANIMATE && !next.isCancelled(),
                "A later independent punch is translated even when the last attack had no paired swing");

            combat.clear();
            BedrockTypes.UNSIGNED_VAR_LONG.write(combat, npc.runtimeId());
            combat.writeByte(ActorEvent.HURT.getValue());
            BedrockTypes.VAR_INT.write(combat, SharedTypes_Legacy_ActorDamageCause.EntityAttack.getValue());
            BedrockTypes.OPTIONAL_POSITION_3F.write(combat, null);
            final PacketWrapperImpl hurt = new PacketWrapperImpl(ClientboundBedrockPackets.ENTITY_EVENT.getId(), combat, user);
            bedrockProtocol.transform(Direction.CLIENTBOUND, State.PLAY, hurt);
            require(hurt.getPacketType() == ClientboundPackets26_3.DAMAGE_EVENT && hurt.get(Types.VAR_INT, 0) == npc.javaId(),
                "Server-authored melee damage feedback is addressed to the correct Java entity");

            combat.clear();
            BedrockTypes.UNSIGNED_VAR_LONG.write(combat, npc.runtimeId());
            BedrockTypes.POSITION_3F.write(combat, new Position3f(0.25F, 0.125F, -0.5F));
            BedrockTypes.UNSIGNED_VAR_LONG.write(combat, 0L);
            final PacketWrapperImpl knockback = new PacketWrapperImpl(ClientboundBedrockPackets.SET_ENTITY_MOTION.getId(), combat, user);
            bedrockProtocol.transform(Direction.CLIENTBOUND, State.PLAY, knockback);
            final var velocity = knockback.get(Types.LOW_PRECISION_VECTOR, 0);
            require(velocity.x() == 0.25 && velocity.y() == 0.125 && velocity.z() == -0.5,
                "Java receives the authoritative knockback vector without a local combat formula");
        } finally {
            combat.release();
        }

        final Position3f corrected = new Position3f(8F, 72F, -4F);
        player.applyServerPositionCorrection(corrected, true);
        require(player.prevPosition().equals(corrected) && player.position().equals(corrected),
            "A server rewind resets the movement sample used by the next input frame");

        final BedrockItem log = new BedrockItem(10);
        log.setNetId(42);
        final var grid = user.get(InventoryTracker.class).getHudContainer();
        grid.setItem(grid.bedrockSlot(2), log);
        user.get(CraftingDataTracker.class).updateCraftingDataList(List.of(new CraftingDataStorage(RecipeType.SHAPELESS, 501,
            new ShapelessRecipe("test:planks", UUID.randomUUID(), "crafting_table", 0,
                List.of(new ItemDescriptor.DefaultDescriptor(10, -1)), List.of(new BedrockItem(20, (short) 0, (byte) 4))))), true);
        final int start = sentToServer.size();
        require(CraftingGrid.take(user, grid, 4, 0, ContainerInput.PICKUP), "Clicking the 2x2 result queues an output request");
        final ByteBuf request = sentToServer.subList(start, sentToServer.size()).stream()
            .filter(packet -> readVarIntId(packet) == ServerboundBedrockPackets.ITEM_STACK_REQUEST.getId())
            .findFirst().orElseThrow().duplicate();
        Types.VAR_INT.readPrimitive(request);
        require(BedrockTypes.UNSIGNED_VAR_INT.read(request) == 1, "One Bedrock request for manual crafting");
        BedrockTypes.VAR_INT.read(request);
        require(BedrockTypes.UNSIGNED_VAR_INT.read(request) == 4, "Craft request includes recipe, results, consume and take");
        BedrockTypes.UNSIGNED_VAR_INT.read(request);
        require(request.readUnsignedByte() == ItemStackRequestActionType.CraftRecipe.getValue()
            && BedrockTypes.UNSIGNED_VAR_INT.read(request) == 501 && request.readUnsignedByte() == 1, "Send the chosen Bedrock recipe ID");
        BedrockTypes.UNSIGNED_VAR_INT.read(request);
        require(request.readUnsignedByte() == ItemStackRequestActionType.CraftResults.getValue()
            && BedrockTypes.UNSIGNED_VAR_INT.read(request) == 1 && BedrockTypes.UNSIGNED_VAR_INT.read(request) == 1
            && request.readUnsignedByte() == 1 && "minecraft:oak_planks".equals(BedrockTypes.STRING.read(request)),
            "Manual output identifies the named oak planks stack on protocol 2225");
        BedrockTypes.VAR_INT.read(request);
        require(request.readUnsignedShortLE() == 4, "Bedrock receives four planks in the result descriptor");
    }

    private static void sendServerboundClick(final UserConnectionImpl user, final int containerId, final int slot,
                                             final int button, final ContainerInput action) throws Exception {
        final ByteBuf buf = Unpooled.buffer();
        try {
            Types.VAR_INT.writePrimitive(buf, containerId);
            Types.VAR_INT.writePrimitive(buf, 0);
            buf.writeShort(slot);
            buf.writeByte(button);
            Types.VAR_INT.writePrimitive(buf, action.ordinal());
            Types.VAR_INT.writePrimitive(buf, 0);
            buf.writeBoolean(false);
            transformServerbound(bedrockProtocol, user, State.PLAY, ServerboundPackets26_3.CONTAINER_CLICK, buf);
        } finally {
            buf.release();
        }
    }

    private static void sendBedrockContainerOpen(final UserConnectionImpl user, final byte containerId, final ContainerType type,
                                                 final BlockPosition position, final long entityUniqueId) throws Exception {
        final ByteBuf buf = Unpooled.buffer();
        try {
            buf.writeByte(containerId);
            buf.writeByte(type.getValue());
            BedrockTypes.BLOCK_POSITION.write(buf, position);
            BedrockTypes.VAR_LONG.write(buf, entityUniqueId);
            transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.CONTAINER_OPEN, buf);
        } finally {
            buf.release();
        }
    }

    private static void sendBedrockContainerClose(final UserConnectionImpl user, final byte containerId, final ContainerType type,
                                                  final boolean serverInitiated) throws Exception {
        final ByteBuf buf = Unpooled.buffer();
        try {
            buf.writeByte(containerId);
            buf.writeByte(type.getValue());
            buf.writeBoolean(serverInitiated);
            transformClientbound(bedrockProtocol, user, State.PLAY, ClientboundBedrockPackets.CONTAINER_CLOSE, buf);
        } finally {
            buf.release();
        }
    }

    private static void transformClientbound(final BedrockProtocol protocol, final UserConnectionImpl user, final State state,
                                             final ClientboundBedrockPackets packet, final ByteBuf buffer) throws Exception {
        final PacketWrapperImpl wrapper = new PacketWrapperImpl(packet.getId(), buffer, user);
        try {
            protocol.transform(Direction.CLIENTBOUND, state, wrapper);
        } catch (final CancelException ignored) {
        }
    }

    private static void transformServerbound(final BedrockProtocol protocol, final UserConnectionImpl user, final State state,
                                             final ServerboundPackets26_3 packet, final ByteBuf buffer) throws Exception {
        final PacketWrapperImpl wrapper = new PacketWrapperImpl(packet.getId(), buffer, user);
        try {
            protocol.transform(Direction.SERVERBOUND, state, wrapper);
        } catch (final CancelException ignored) {
        }
    }

    private static int readVarIntId(final ByteBuf packet) {
        final int readerIndex = packet.readerIndex();
        try {
            return Types.VAR_INT.readPrimitive(packet);
        } finally {
            packet.readerIndex(readerIndex);
        }
    }

    private static byte[] encryptContentsFile(final String contentId, final byte[] key, final String json) throws Exception {
        final byte[] header = new byte[256];
        header[4] = (byte) 0xFC;
        header[5] = (byte) 0xB9;
        header[6] = (byte) 0xCF;
        header[7] = (byte) 0x9B;
        final byte[] idBytes = contentId.getBytes(StandardCharsets.UTF_8);
        header[16] = (byte) idBytes.length;
        System.arraycopy(idBytes, 0, header, 17, idBytes.length);
        final byte[] encrypted = aesCfb8Encrypt(key, json.getBytes(StandardCharsets.UTF_8));
        final byte[] out = new byte[header.length + encrypted.length];
        System.arraycopy(header, 0, out, 0, header.length);
        System.arraycopy(encrypted, 0, out, header.length, encrypted.length);
        return out;
    }

    private static byte[] aesCfb8Encrypt(final byte[] key, final byte[] plaintext) throws Exception {
        final Cipher cipher = Cipher.getInstance("AES/CFB8/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(Arrays.copyOf(key, 16)));
        return cipher.doFinal(plaintext);
    }

    private static byte[] createUncompressedTga2x2(final int alpha, final int red, final int green, final int blue) {
        final byte[] tga = new byte[18 + 4 * 4];
        tga[2] = 2; // uncompressed true-color
        tga[12] = 2; // width=2
        tga[14] = 2; // height=2
        tga[16] = 32; // 32 bpp BGRA
        tga[17] = 0x28; // top-left origin, 8 alpha bits
        for (int i = 0; i < 4; i++) {
            final int offset = 18 + i * 4;
            tga[offset] = (byte) blue;
            tga[offset + 1] = (byte) green;
            tga[offset + 2] = (byte) red;
            tga[offset + 3] = (byte) alpha;
        }
        return tga;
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

    private static final class CapturingUserConnection extends UserConnectionImpl {

        private final List<ByteBuf> sentToClient;
        private final List<ByteBuf> sentToServer;

        private CapturingUserConnection(final EmbeddedChannel channel, final List<ByteBuf> sentToClient) {
            this(channel, sentToClient, new ArrayList<>());
        }

        private CapturingUserConnection(final EmbeddedChannel channel, final List<ByteBuf> sentToClient, final List<ByteBuf> sentToServer) {
            super(channel, true);
            this.sentToClient = sentToClient;
            this.sentToServer = sentToServer;
        }

        @Override
        public void sendRawPacket(final ByteBuf packet) {
            this.sentToClient.add(packet);
        }

        @Override
        public void scheduleSendRawPacket(final ByteBuf packet) {
            this.sentToClient.add(packet);
        }

        @Override
        public void sendRawPacketToServer(final ByteBuf packet) {
            this.sentToServer.add(packet);
        }

        @Override
        public void scheduleSendRawPacketToServer(final ByteBuf packet) {
            this.sentToServer.add(packet);
        }

    }

}
