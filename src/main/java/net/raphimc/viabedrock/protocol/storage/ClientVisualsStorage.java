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

import com.viaversion.viaversion.api.connection.StorableObject;
import net.raphimc.viabedrock.protocol.data.enums.bedrock.generated.HudElement;

import java.util.ArrayList;
import java.util.List;

public final class ClientVisualsStorage implements StorableObject {

    private volatile int hiddenHud;
    private volatile List<CameraShake> cameraShakes = List.of();

    public void setHudVisibility(final int elements, final boolean hidden) {
        this.hiddenHud = hidden ? this.hiddenHud | elements : this.hiddenHud & ~elements;
    }

    public boolean isHudHidden(final HudElement element) {
        return (this.hiddenHud & (1 << element.getValue())) != 0;
    }

    public List<CameraShake> cameraShakes() {
        return this.cameraShakes;
    }

    public void addCameraShake(final float intensity, final float duration, final boolean rotational) {
        if (!Float.isFinite(intensity) || !Float.isFinite(duration) || intensity <= 0 || duration <= 0) {
            return;
        }
        final long now = System.nanoTime();
        final List<CameraShake> active = new ArrayList<>();
        for (CameraShake shake : this.cameraShakes) {
            if (shake.remaining(now) > 0) {
                active.add(shake);
            }
        }
        active.add(new CameraShake(Math.min(4F, intensity), duration, rotational, now));
        this.cameraShakes = List.copyOf(active);
    }

    public void stopCameraShake() {
        this.cameraShakes = List.of();
    }

    public record CameraShake(float intensity, float duration, boolean rotational, long startNanos) {

        public double elapsed(final long now) {
            return (now - this.startNanos) / 1_000_000_000D;
        }

        public double remaining(final long now) {
            return this.duration - this.elapsed(now);
        }

    }

}
