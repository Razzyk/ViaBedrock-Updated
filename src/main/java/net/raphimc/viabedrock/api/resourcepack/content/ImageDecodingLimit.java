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
package net.raphimc.viabedrock.api.resourcepack.content;

final class ImageDecodingLimit {

    private static final long MAX_ARRAY_PIXELS = (Integer.MAX_VALUE - 8) / 4L;

    private ImageDecodingLimit() {
    }

    static void require(final long width, final long height) {
        require(width, height, Runtime.getRuntime().maxMemory());
    }

    static void require(final long width, final long height, final long maxMemory) {
        if (width <= 0 || height <= 0 || width > MAX_ARRAY_PIXELS || height > MAX_ARRAY_PIXELS / width) {
            throw new IllegalArgumentException("Image dimensions " + width + "x" + height + " exceed the array pixel limit");
        }
        final long pixels = width * height;
        if (pixels * 4L > Math.max(1L, maxMemory / 8L)) {
            throw new IllegalArgumentException("Image dimensions " + width + "x" + height + " exceed the heap decoding limit");
        }
    }

}
