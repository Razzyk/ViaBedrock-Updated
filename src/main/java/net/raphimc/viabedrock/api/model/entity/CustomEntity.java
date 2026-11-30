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
package net.raphimc.viabedrock.api.model.entity;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.Quaternion;
import com.viaversion.viaversion.api.minecraft.Vector3d;
import com.viaversion.viaversion.api.minecraft.Vector3f;
import com.viaversion.viaversion.api.minecraft.data.StructuredDataContainer;
import com.viaversion.viaversion.api.minecraft.data.StructuredDataKey;
import com.viaversion.viaversion.api.minecraft.entities.EntityTypes26_3;
import com.viaversion.viaversion.api.minecraft.entitydata.EntityData;
import com.viaversion.viaversion.api.minecraft.item.StructuredItem;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.api.type.types.version.VersionedTypes;
import com.viaversion.viaversion.protocols.v26_2to26_3.packet.ClientboundPackets26_3;
import net.raphimc.viabedrock.ViaBedrock;
import net.raphimc.viabedrock.api.modinterface.ViaBedrockUtilityInterface;
import net.raphimc.viabedrock.api.resourcepack.definition.AnimationDefinitions;
import net.raphimc.viabedrock.api.resourcepack.definition.EntityDefinitions;
import net.raphimc.viabedrock.api.util.MathUtil;
import net.raphimc.viabedrock.api.util.MoLangEngine;
import net.raphimc.viabedrock.api.util.TextUtil;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorDataIds;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.ActorFlags;
import net.raphimc.viabedrock.protocol.data.generated.java.EntityDataFields;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.rewriter.resourcepack.CustomEntityResourceRewriter;
import net.raphimc.viabedrock.protocol.storage.ChannelStorage;
import net.raphimc.viabedrock.protocol.storage.EntityTracker;
import net.raphimc.viabedrock.protocol.storage.ResourcePackStorage;
import org.cube.converter.data.bedrock.BedrockEntityData;
import org.cube.converter.data.bedrock.controller.BedrockRenderController;
import team.unnamed.mocha.runtime.Scope;
import team.unnamed.mocha.runtime.binding.JavaObjectBinding;
import team.unnamed.mocha.runtime.standard.MochaMath;
import team.unnamed.mocha.runtime.value.MutableObjectBinding;
import team.unnamed.mocha.runtime.value.Value;

import java.io.IOException;
import java.util.*;
import java.util.logging.Level;

public class CustomEntity extends Entity {

    private static final Scope BASE_SCOPE = Scope.create();

    static {
        //noinspection UnstableApiUsage
        BASE_SCOPE.set("math", JavaObjectBinding.of(MochaMath.class, null, new MochaMath()));
        BASE_SCOPE.readOnly(true);
    }

    private final EntityDefinitions.EntityDefinition entityDefinition;
    private final Map<String, String> inverseGeometryMap = new HashMap<>();
    private final Map<String, String> inverseTextureMap = new HashMap<>();
    private final Scope entityScope = BASE_SCOPE.copy();
    private final List<EvaluatedModel> models = new ArrayList<>();
    private final List<ItemDisplayEntity> partEntities = new ArrayList<>();
    private Entity nameTag;
    private String renderedName = "";
    private boolean spawned;
    private Position3f lastPosition;
    private float groundSpeed;
    private AnimationDefinitions.AnimationDefinition activeAnimation;
    private int animationStartAge;
    private AnimationDefinitions.PoseTransform lastAppliedTransform = AnimationDefinitions.PoseTransform.IDENTITY;

    public CustomEntity(final UserConnection user, final long uniqueId, final long runtimeId, final String type, final int javaId, final EntityDefinitions.EntityDefinition entityDefinition) {
        super(user, uniqueId, runtimeId, type, javaId, UUID.randomUUID(), EntityTypes26_3.INTERACTION);
        this.entityDefinition = entityDefinition;

        final MutableObjectBinding variableBinding = new MutableObjectBinding();
        this.entityScope.set("variable", variableBinding);
        this.entityScope.set("v", variableBinding);
        try {
            for (String initExpression : this.entityDefinition.entityData().getScripts().initialize()) {
                MoLangEngine.eval(this.entityScope, initExpression);
            }
        } catch (final Throwable e) {
            ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to initialize custom entity variables", e);
        }

        final MutableObjectBinding geometryBinding = new MutableObjectBinding();
        for (Map.Entry<String, String> entry : entityDefinition.entityData().getGeometries().entrySet()) {
            geometryBinding.set(entry.getKey(), Value.of(entry.getValue()));
            this.inverseGeometryMap.putIfAbsent(entry.getValue(), entry.getKey());
        }
        geometryBinding.block();
        this.entityScope.set("geometry", geometryBinding);

        final MutableObjectBinding textureBinding = new MutableObjectBinding();
        for (Map.Entry<String, String> entry : entityDefinition.entityData().getTextures().entrySet()) {
            textureBinding.set(entry.getKey(), Value.of(entry.getValue()));
            this.inverseTextureMap.putIfAbsent(entry.getValue(), entry.getKey());
        }
        textureBinding.block();
        this.entityScope.set("texture", textureBinding);

        final MutableObjectBinding materialBinding = new MutableObjectBinding();
        materialBinding.block();
        this.entityScope.set("material", materialBinding);

        this.entityScope.readOnly(true);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.position != null && this.lastPosition != null) {
            final float dx = this.position.x() - this.lastPosition.x();
            final float dz = this.position.z() - this.lastPosition.z();
            this.groundSpeed = (float) Math.sqrt(dx * dx + dz * dz) * 20F;
        } else {
            this.groundSpeed = 0F;
        }
        this.lastPosition = this.position;

        if (!this.spawned) {
            return;
        }
        if (this.activeAnimation == null) {
            this.tryStartDefaultAnimation();
        }
        if (this.activeAnimation != null && !this.partEntities.isEmpty()) {
            final float elapsedSeconds = (this.age - this.animationStartAge) / 20F;
            if (this.activeAnimation.isFinished(elapsedSeconds)) {
                this.activeAnimation = null;
                this.applyAnimationPose(AnimationDefinitions.PoseTransform.IDENTITY);
            } else {
                this.applyAnimationPose(this.activeAnimation.sampleRootPose(elapsedSeconds));
            }
        }
    }

    public void triggerAnimation(final String animation, final String nextState, final String stopCondition,
                                 final String controller, final float blendOutTime) {
        final ChannelStorage channelStorage = this.user.get(ChannelStorage.class);
        if (channelStorage != null && channelStorage.hasChannel(ViaBedrockUtilityInterface.CONFIRM_CHANNEL)) {
            ViaBedrockUtilityInterface.animateCustomEntity(this.user, this.javaUuid(), animation, nextState, stopCondition, controller, blendOutTime);
        }

        final ResourcePackStorage packs = this.user.get(ResourcePackStorage.class);
        if (packs == null) {
            return;
        }
        String resolvedName = animation;
        if (resolvedName != null && this.entityDefinition.entityData().getAnimations().containsKey(resolvedName)) {
            resolvedName = this.entityDefinition.entityData().getAnimations().get(resolvedName);
        }
        final AnimationDefinitions.AnimationDefinition definition = resolvedName != null ? packs.getAnimations().get(resolvedName) : null;
        if (definition != null) {
            this.activeAnimation = definition;
            this.animationStartAge = this.age;
            if (this.spawned && !this.partEntities.isEmpty()) {
                this.applyAnimationPose(definition.sampleRootPose(0F));
            }
        }
    }

    private void tryStartDefaultAnimation() {
        final ResourcePackStorage packs = this.user.get(ResourcePackStorage.class);
        if (packs == null || this.entityDefinition.entityData().getAnimations().isEmpty()) {
            return;
        }
        for (String animId : this.entityDefinition.entityData().getAnimations().values()) {
            final AnimationDefinitions.AnimationDefinition definition = packs.getAnimations().get(animId);
            if (definition != null && definition.loop()) {
                this.activeAnimation = definition;
                this.animationStartAge = this.age;
                return;
            }
        }
    }

    private void applyAnimationPose(final AnimationDefinitions.PoseTransform pose) {
        if (pose.equals(this.lastAppliedTransform)) {
            return;
        }
        this.lastAppliedTransform = pose;
        final Quaternion rotation = eulerDegreesToQuaternion(pose.rx(), pose.ry(), pose.rz());
        for (ItemDisplayEntity partEntity : this.partEntities) {
            partEntity.updateTransform(pose, rotation);
        }
    }

    private static Quaternion eulerDegreesToQuaternion(final float pitchDeg, final float yawDeg, final float rollDeg) {
        final double x = Math.toRadians(pitchDeg) * 0.5D;
        final double y = Math.toRadians(-yawDeg) * 0.5D;
        final double z = Math.toRadians(rollDeg) * 0.5D;
        final double cx = Math.cos(x);
        final double sx = Math.sin(x);
        final double cy = Math.cos(y);
        final double sy = Math.sin(y);
        final double cz = Math.cos(z);
        final double sz = Math.sin(z);
        final float qx = (float) (sx * cy * cz - cx * sy * sz);
        final float qy = (float) (cx * sy * cz + sx * cy * sz);
        final float qz = (float) (cx * cy * sz - sx * sy * cz);
        final float qw = (float) (cx * cy * cz + sx * sy * sz);
        return new Quaternion(qx, qy, qz, qw);
    }

    @Override
    public void setPosition(final Position3f position) {
        super.setPosition(position);

        if (!this.spawned) {
            this.evaluateRenderControllerChange();
            this.spawn();
        } else {
            this.partEntities.forEach(ItemDisplayEntity::updatePositionAndRotation);
        }
        if (this.nameTag != null) {
            this.moveNameTag();
        }
    }

    @Override
    public void setRotation(final Position3f rotation) {
        super.setRotation(rotation);

        if (this.spawned) {
            this.partEntities.forEach(ItemDisplayEntity::updatePositionAndRotation);
        }
    }

    @Override
    public void remove() {
        super.remove();
        this.despawn();
        this.removeNameTag();
    }

    @Override
    protected void updateNameTag(final List<EntityData> javaEntityData) {
        final String label = this.displayName();
        this.setName(label);
        if (label.isBlank() || !this.alwaysShowName()) {
            this.removeNameTag();
            return;
        }
        if (this.position == null) {
            return;
        }
        if (this.nameTag == null) {
            final EntityTracker tracker = this.user.get(EntityTracker.class);
            this.nameTag = new Entity(this.user, 0L, 0L, null, tracker.getNextJavaEntityId(), UUID.randomUUID(), EntityTypes26_3.TEXT_DISPLAY);
            final PacketWrapper spawn = PacketWrapper.create(ClientboundPackets26_3.ADD_ENTITY, this.user);
            final Position3f anchor = this.nameTagPosition();
            spawn.write(Types.VAR_INT, this.nameTag.javaId());
            spawn.write(Types.UUID, this.nameTag.javaUuid());
            spawn.write(Types.VAR_INT, this.nameTag.javaType().getId());
            spawn.write(Types.DOUBLE, (double) anchor.x());
            spawn.write(Types.DOUBLE, (double) anchor.y());
            spawn.write(Types.DOUBLE, (double) anchor.z());
            spawn.write(Types.LOW_PRECISION_VECTOR, Vector3d.ZERO);
            spawn.write(Types.BYTE, (byte) 0);
            spawn.write(Types.BYTE, (byte) 0);
            spawn.write(Types.BYTE, (byte) 0);
            spawn.write(Types.VAR_INT, 0);
            spawn.send(BedrockProtocol.class);
        }
        if (!this.renderedName.equals(label)) {
            this.renderedName = label;
            this.nameTag.sendEntityData(List.of(
                new EntityData(this.nameTag.getJavaEntityDataIndex(EntityDataFields.BILLBOARD_RENDER_CONSTRAINTS), VersionedTypes.V26_3.entityDataTypes.byteType, (byte) 3),
                new EntityData(this.nameTag.getJavaEntityDataIndex(EntityDataFields.TEXT), VersionedTypes.V26_3.entityDataTypes.componentType, TextUtil.stringToNbt(label))
            ));
        }
        this.moveNameTag();
    }

    private Position3f nameTagPosition() {
        final EntityData heightData = this.entityData.get(ActorDataIds.RESERVED_054);
        final float height = heightData != null && heightData.getValue() instanceof Number value && value.floatValue() > 0F
            ? Math.min(value.floatValue(), 64F) : 1.8F;
        return this.javaPosition().add(0F, height + 0.3F, 0F);
    }

    private void moveNameTag() {
        final Position3f anchor = this.nameTagPosition();
        final PacketWrapper sync = PacketWrapper.create(ClientboundPackets26_3.ENTITY_POSITION_SYNC, this.user);
        sync.write(Types.VAR_INT, this.nameTag.javaId());
        sync.write(Types.VAR_INT, 1); // Stepped
        sync.write(Types.VAR_INT, 1); // One step
        sync.write(Types.DOUBLE, (double) anchor.x());
        sync.write(Types.DOUBLE, (double) anchor.y());
        sync.write(Types.DOUBLE, (double) anchor.z());
        sync.write(Types.VAR_INT, 3); // Interpolation ticks
        sync.write(Types.FLOAT, 0F);
        sync.write(Types.FLOAT, 0F);
        sync.write(Types.BOOLEAN, true);
        sync.send(BedrockProtocol.class);
    }

    private void removeNameTag() {
        if (this.nameTag != null) {
            final PacketWrapper remove = PacketWrapper.create(ClientboundPackets26_3.REMOVE_ENTITIES, this.user);
            remove.write(Types.VAR_INT_ARRAY_PRIMITIVE, new int[]{this.nameTag.javaId()});
            remove.send(BedrockProtocol.class);
            this.nameTag = null;
            this.renderedName = "";
        }
    }

    @Override
    protected void onEntityDataChanged() {
        super.onEntityDataChanged();

        if (this.evaluateRenderControllerChange()) {
            this.despawn();
            this.spawn();
        }
    }

    private void spawn() {
        this.spawned = true;
        if (this.models.isEmpty()) {
            return;
        }

        final EntityTracker entityTracker = this.user.get(EntityTracker.class);
        final ResourcePackStorage resourcePackStorage = this.user.get(ResourcePackStorage.class);
        final ChannelStorage channelStorage = this.user.get(ChannelStorage.class);
        if (channelStorage.hasChannel(ViaBedrockUtilityInterface.CONFIRM_CHANNEL)) {
            ViaBedrockUtilityInterface.spawnCustomEntity(this.user, this.javaUuid(), this.entityDefinition.identifier(), this.entityData());
            return;
        }

        for (EvaluatedModel model : this.models) {
            final String converterKey = this.entityDefinition.identifier() + "_" + model.key();
            if (!resourcePackStorage.getConverterData().containsKey("ce_" + converterKey + "_scale")) {
                continue;
            }

            final float scale = (float) resourcePackStorage.getConverterData().get("ce_" + converterKey + "_scale");
            final ItemDisplayEntity partEntity = new ItemDisplayEntity(entityTracker.getNextJavaEntityId(), scale);
            this.partEntities.add(partEntity);
            final List<EntityData> javaEntityData = new ArrayList<>();

            final StructuredDataContainer data = ProtocolConstants.createStructuredDataContainer();
            data.set(StructuredDataKey.ITEM_MODEL, CustomEntityResourceRewriter.getItemModel(this.entityDefinition.identifier()));
            data.set(StructuredDataKey.CUSTOM_MODEL_DATA1_21_4, CustomEntityResourceRewriter.getCustomModelData(model.key()));
            final StructuredItem item = new StructuredItem(BedrockProtocol.MAPPINGS.getJavaItems().get("minecraft:paper"), 1, data);
            javaEntityData.add(new EntityData(partEntity.getJavaEntityDataIndex(EntityDataFields.ITEM_STACK), VersionedTypes.V26_3.entityDataTypes.itemType, item));

            javaEntityData.add(new EntityData(partEntity.getJavaEntityDataIndex(EntityDataFields.SCALE), VersionedTypes.V26_3.entityDataTypes.vector3FType, new Vector3f(scale, scale, scale)));
            javaEntityData.add(new EntityData(partEntity.getJavaEntityDataIndex(EntityDataFields.TRANSLATION), VersionedTypes.V26_3.entityDataTypes.vector3FType, new Vector3f(0F, scale * 0.5F, 0F)));

            final PacketWrapper addEntity = PacketWrapper.create(ClientboundPackets26_3.ADD_ENTITY, this.user);
            addEntity.write(Types.VAR_INT, partEntity.javaId()); // entity id
            addEntity.write(Types.UUID, partEntity.javaUuid()); // uuid
            addEntity.write(Types.VAR_INT, partEntity.javaType().getId()); // type id
            addEntity.write(Types.DOUBLE, (double) this.position.x()); // x
            addEntity.write(Types.DOUBLE, (double) this.position.y()); // y
            addEntity.write(Types.DOUBLE, (double) this.position.z()); // z
            addEntity.write(Types.LOW_PRECISION_VECTOR, Vector3d.ZERO); // velocity
            addEntity.write(Types.BYTE, MathUtil.float2Byte(this.rotation.x())); // pitch
            addEntity.write(Types.BYTE, MathUtil.float2Byte(this.rotation.y())); // yaw
            addEntity.write(Types.BYTE, MathUtil.float2Byte(this.rotation.z())); // head yaw
            addEntity.write(Types.VAR_INT, 0); // data
            addEntity.send(BedrockProtocol.class);

            final PacketWrapper setEntityData = PacketWrapper.create(ClientboundPackets26_3.SET_ENTITY_DATA, this.user);
            setEntityData.write(Types.VAR_INT, partEntity.javaId()); // entity id
            setEntityData.write(VersionedTypes.V26_3.entityDataList, javaEntityData); // entity data
            setEntityData.send(BedrockProtocol.class);
        }
    }

    private void despawn() {
        this.spawned = false;
        if (this.partEntities.isEmpty()) {
            return;
        }
        final int[] entityIds = new int[this.partEntities.size()];
        for (int i = 0; i < this.partEntities.size(); i++) {
            entityIds[i] = this.partEntities.get(i).javaId();
        }
        this.partEntities.clear();
        final PacketWrapper removeEntities = PacketWrapper.create(ClientboundPackets26_3.REMOVE_ENTITIES, this.user);
        removeEntities.write(Types.VAR_INT_ARRAY_PRIMITIVE, entityIds); // entity ids
        removeEntities.send(BedrockProtocol.class);
    }

    private boolean evaluateRenderControllerChange() {
        final Scope executionScope = this.entityScope.copy();
        final MutableObjectBinding queryBinding = new MutableObjectBinding();
        if (this.entityData.containsKey(ActorDataIds.VARIANT)) {
            queryBinding.set("variant", Value.of(this.entityData.get(ActorDataIds.VARIANT).<Integer>value()));
        }
        if (this.entityData.containsKey(ActorDataIds.MARK_VARIANT)) {
            queryBinding.set("mark_variant", Value.of(this.entityData.get(ActorDataIds.MARK_VARIANT).<Integer>value()));
        }
        if (this.entityData.containsKey(ActorDataIds.SKIN_ID)) {
            queryBinding.set("skin_id", Value.of(this.entityData.get(ActorDataIds.SKIN_ID).<Integer>value()));
        }
        queryBinding.set("life_time", Value.of(this.age / 20D));
        queryBinding.set("anim_time", Value.of((this.age - this.animationStartAge) / 20D));
        queryBinding.set("ground_speed", Value.of((double) this.groundSpeed));
        queryBinding.set("is_moving", Value.of(this.groundSpeed > 0.05F));
        queryBinding.set("is_on_ground", Value.of(this.onGround));

        final Set<ActorFlags> entityFlags = this.entityFlags();
        for (Map.Entry<ActorFlags, String> entry : BedrockProtocol.MAPPINGS.getBedrockEntityFlagMoLangQueries().entrySet()) {
            if (entityFlags.contains(entry.getKey())) {
                queryBinding.set(entry.getValue(), Value.of(true));
            }
        }
        if (entityFlags.contains(ActorFlags.ONFIRE)) { // "on fire" flag has two names in MoLang
            queryBinding.set("is_onfire", Value.of(true));
        }

        queryBinding.block();
        executionScope.set("query", queryBinding);
        executionScope.set("q", queryBinding);

        for (String preAnim : this.entityDefinition.entityData().getScripts().pre_animation()) {
            try {
                MoLangEngine.eval(executionScope, preAnim);
            } catch (final Throwable ignored) {
            }
        }

        final List<EvaluatedModel> newModels = new ArrayList<>();
        final ResourcePackStorage resourcePackStorage = user.get(ResourcePackStorage.class);
        for (BedrockEntityData.RenderController entityRenderController : this.entityDefinition.entityData().getControllers()) {
            final BedrockRenderController renderController = resourcePackStorage.getRenderControllers().get(entityRenderController.identifier());
            if (renderController == null) {
                continue;
            }
            if (!entityRenderController.condition().isBlank()) {
                try {
                    final Value conditionResult = MoLangEngine.eval(executionScope, entityRenderController.condition());
                    if (!conditionResult.getAsBoolean()) {
                        continue;
                    }
                } catch (final Throwable e) {
                    ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to evaluate render controller condition", e);
                    continue;
                }
            }

            try {
                final Scope renderControllerGeometryScope = executionScope.copy();
                renderControllerGeometryScope.set("array", this.getArrayBinding(executionScope, renderController.geometries()));
                final Scope renderControllerTextureScope = executionScope.copy();
                renderControllerTextureScope.set("array", this.getArrayBinding(executionScope, renderController.textures()));

                final String geometryValue = MoLangEngine.eval(renderControllerGeometryScope, renderController.geometryExpression()).getAsString();
                final String geometryName = this.inverseGeometryMap.get(geometryValue);
                for (String textureExpression : renderController.textureExpressions()) {
                    final String textureValue = MoLangEngine.eval(renderControllerTextureScope, textureExpression).getAsString();
                    final String textureName = this.inverseTextureMap.get(textureValue);
                    if (geometryName != null && textureName != null) {
                        newModels.add(new EvaluatedModel(geometryName + "_" + textureName, geometryValue, textureValue));
                    }
                }
            } catch (final Throwable e) {
                ViaBedrock.getPlatform().getLogger().log(Level.WARNING, "Failed to evaluate render controller", e);
                return replaceModels(this.models, List.of());
            }
        }

        return replaceModels(this.models, newModels);
    }

    static boolean replaceModels(final List<EvaluatedModel> current, final List<EvaluatedModel> next) {
        if (current.equals(next)) {
            return false;
        }
        current.clear();
        current.addAll(next);
        return true;
    }

    private MutableObjectBinding getArrayBinding(final Scope executionScope, final List<BedrockRenderController.Array> arrays) throws IOException {
        final MutableObjectBinding arrayBinding = new MutableObjectBinding();
        for (BedrockRenderController.Array array : arrays) {
            if (array.name().toLowerCase(Locale.ROOT).startsWith("array.")) {
                final String[] resolvedExpressions = new String[array.values().size()];
                for (int i = 0; i < array.values().size(); i++) {
                    resolvedExpressions[i] = MoLangEngine.eval(executionScope, array.values().get(i)).getAsString();
                }
                arrayBinding.set(array.name().substring(6), Value.of(resolvedExpressions));
            }
        }
        arrayBinding.block();
        return arrayBinding;
    }

    public record EvaluatedModel(String key, String geometryValue, String textureValue) {
    }

    private class ItemDisplayEntity extends Entity {

        private final float baseScale;

        ItemDisplayEntity(final int javaId, final float baseScale) {
            super(CustomEntity.this.user, 0L, 0L, null, javaId, UUID.randomUUID(), EntityTypes26_3.ITEM_DISPLAY);
            this.baseScale = baseScale;
        }

        public void updateTransform(final AnimationDefinitions.PoseTransform pose, final Quaternion rotation) {
            final List<EntityData> data = new ArrayList<>(5);
            data.add(new EntityData(this.getJavaEntityDataIndex(EntityDataFields.TRANSFORMATION_INTERPOLATION_START_DELTA_TICKS),
                VersionedTypes.V26_3.entityDataTypes.varIntType, 0));
            data.add(new EntityData(this.getJavaEntityDataIndex(EntityDataFields.TRANSFORMATION_INTERPOLATION_DURATION),
                VersionedTypes.V26_3.entityDataTypes.varIntType, 2));
            data.add(new EntityData(this.getJavaEntityDataIndex(EntityDataFields.TRANSLATION),
                VersionedTypes.V26_3.entityDataTypes.vector3FType,
                new Vector3f(pose.tx(), this.baseScale * 0.5F + pose.ty(), pose.tz())));
            data.add(new EntityData(this.getJavaEntityDataIndex(EntityDataFields.LEFT_ROTATION),
                VersionedTypes.V26_3.entityDataTypes.quaternionType, rotation));
            data.add(new EntityData(this.getJavaEntityDataIndex(EntityDataFields.SCALE),
                VersionedTypes.V26_3.entityDataTypes.vector3FType,
                new Vector3f(this.baseScale * pose.sx(), this.baseScale * pose.sy(), this.baseScale * pose.sz())));
            this.sendEntityData(data);
        }

        public void updatePositionAndRotation() {
            final PacketWrapper entityPositionSync = PacketWrapper.create(ClientboundPackets26_3.ENTITY_POSITION_SYNC, this.user);
            entityPositionSync.write(Types.VAR_INT, this.javaId()); // entity id
            entityPositionSync.write(Types.VAR_INT, 1); // Stepped
            entityPositionSync.write(Types.VAR_INT, 1); // 1 step
            entityPositionSync.write(Types.DOUBLE, (double) CustomEntity.this.position.x()); // x
            entityPositionSync.write(Types.DOUBLE, (double) CustomEntity.this.position.y()); // y
            entityPositionSync.write(Types.DOUBLE, (double) CustomEntity.this.position.z()); // z
            entityPositionSync.write(Types.VAR_INT, 3); // INTERPOLATION_STEP_TICKS
            entityPositionSync.write(Types.FLOAT, CustomEntity.this.rotation.y()); // yaw
            entityPositionSync.write(Types.FLOAT, CustomEntity.this.rotation.x()); // pitch
            entityPositionSync.write(Types.BOOLEAN, CustomEntity.this.isOnGround()); // on ground
            entityPositionSync.send(BedrockProtocol.class);
        }

    }

}
