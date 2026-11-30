/*
 * This file is part of ViaFabricPlus Bedrock - https://github.com/ViaVersionAddons/viafabricplus-bedrock
 * Copyright (C) 2021-2026 the original authors
 *                         - Florian Reuth <git@florianreuth.de>
 *                         - RK_01/RaphiMC
 * Copyright (C) 2023-2026 ViaVersion and contributors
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

package com.viaversion.viafabricplus.bedrock.injection.mixin.features.visuals;

import com.viaversion.viafabricplus.bedrock.features.visuals.BedrockVisuals;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.raphimc.viabedrock.protocol.model.Position2f;
import net.raphimc.viabedrock.protocol.model.Position3f;
import net.raphimc.viabedrock.protocol.storage.ClientVisualsStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class MixinCamera {

    @Shadow
    private boolean detached;

    @Shadow
    public abstract Vec3 position();

    @Shadow
    public abstract float xRot();

    @Shadow
    public abstract float yRot();

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void move(float forward, float up, float side);

    @Inject(method = "update", at = @At("RETURN"))
    private void applyBedrockCameraEffects(final CallbackInfo ci) {
        final ClientVisualsStorage visuals = BedrockVisuals.current();
        if (visuals == null) {
            return;
        }
        final long now = System.nanoTime();
        this.applyBedrockCameraPreset(visuals.cameraState(), now);
        this.applyBedrockCameraShake(visuals, now);
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void applyBedrockCameraFov(final float partialTicks, final CallbackInfoReturnable<Float> cir) {
        final ClientVisualsStorage visuals = BedrockVisuals.current();
        if (visuals == null) {
            return;
        }
        final ClientVisualsStorage.CameraFov fov = visuals.cameraFov();
        if (fov == null) {
            return;
        }
        final float baseFov = cir.getReturnValue();
        final float progress = (float) fov.progress(System.nanoTime());
        final float result = baseFov + (fov.targetFov() - baseFov) * progress;
        if (Float.isFinite(result)) {
            cir.setReturnValue(result);
        }
    }

    @Unique
    private void applyBedrockCameraPreset(final ClientVisualsStorage.CameraState state, final long now) {
        if (state == null) {
            return;
        }
        final double progress = state.progress(now);
        final Vec3 currentPos = this.position();
        double x = currentPos.x;
        double y = currentPos.y;
        double z = currentPos.z;
        boolean moved = false;

        if (state.position() != null) {
            final Position3f target = state.position();
            final Position3f start = state.startPosition();
            if (start != null && progress < 1D) {
                x = start.x() + (target.x() - start.x()) * progress;
                y = start.y() + (target.y() - start.y()) * progress;
                z = start.z() + (target.z() - start.z()) * progress;
            } else {
                x = target.x();
                y = target.y();
                z = target.z();
            }
            moved = true;
            this.detached = true;
        }
        if (state.entityOffset() != null) {
            x += state.entityOffset().x();
            y += state.entityOffset().y();
            z += state.entityOffset().z();
            moved = true;
        }
        if (moved) {
            this.setPosition(x, y, z);
        }

        if (state.facing() != null) {
            final double dx = state.facing().x() - x;
            final double dy = state.facing().y() - y;
            final double dz = state.facing().z() - z;
            final double horizontal = Math.sqrt(dx * dx + dz * dz);
            final float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90D);
            final float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horizontal)));
            this.setRotation(yaw, pitch);
        } else if (state.rotation() != null) {
            final Position2f targetRot = state.rotation();
            final Position2f startRot = state.startRotation();
            final float pitch;
            final float yaw;
            if (startRot != null && progress < 1D) {
                pitch = (float) (startRot.x() + (targetRot.x() - startRot.x()) * progress);
                yaw = (float) (startRot.y() + (targetRot.y() - startRot.y()) * progress);
            } else {
                pitch = targetRot.x();
                yaw = targetRot.y();
            }
            this.setRotation(yaw, pitch);
        }

        if ("minecraft:third_person".equals(state.presetName()) || "minecraft:follow_orbit".equals(state.presetName())) {
            this.detached = true;
            final float radius = state.radius() != null ? state.radius() : 4F;
            this.move(-radius, 0F, 0F);
        } else if ("minecraft:third_person_front".equals(state.presetName())) {
            this.detached = true;
            this.setRotation(this.yRot() + 180F, -this.xRot());
            final float radius = state.radius() != null ? state.radius() : 4F;
            this.move(-radius, 0F, 0F);
        }
        if (state.viewOffset() != null) {
            this.move(0F, state.viewOffset().y(), state.viewOffset().x());
        }
    }

    @Unique
    private void applyBedrockCameraShake(final ClientVisualsStorage visuals, final long now) {
        final var shakes = visuals.cameraShakes();
        if (shakes.isEmpty()) {
            return;
        }
        float yaw = 0;
        float pitch = 0;
        float up = 0;
        float side = 0;
        for (ClientVisualsStorage.CameraShake shake : shakes) {
            final double remaining = shake.remaining(now);
            if (remaining <= 0) {
                continue;
            }
            final double elapsed = shake.elapsed(now);
            final double fadeWindow = Math.max(0.001, Math.min(shake.duration(), 0.35));
            final double fade = Math.min(1, remaining / fadeWindow);
            final float x = (float) (shake.intensity() * fade * Math.sin(elapsed * 54));
            final float y = (float) (shake.intensity() * fade * Math.sin(elapsed * 71));
            if (shake.rotational()) {
                yaw += x;
                pitch += y;
            } else {
                side += x * 0.05F;
                up += y * 0.05F;
            }
        }
        if (yaw != 0 || pitch != 0) {
            this.setRotation(this.yRot() + yaw, this.xRot() + pitch);
        }
        if (side != 0 || up != 0) {
            this.move(0, up, side);
        }
    }

}
