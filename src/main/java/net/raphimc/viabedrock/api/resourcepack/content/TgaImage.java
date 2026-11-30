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

import java.awt.image.BufferedImage;

final class TgaImage {

    private TgaImage() {
    }

    static BufferedImage decode(final byte[] data) {
        if (data == null || data.length < 18) {
            throw new IllegalArgumentException("TGA header too short");
        }
        final int idLength = data[0] & 0xFF;
        final int colorMapType = data[1] & 0xFF;
        final int imageType = data[2] & 0xFF;
        final int colorMapOrigin = (data[3] & 0xFF) | ((data[4] & 0xFF) << 8);
        final int colorMapLength = (data[5] & 0xFF) | ((data[6] & 0xFF) << 8);
        final int colorMapDepth = data[7] & 0xFF;
        final int width = (data[12] & 0xFF) | ((data[13] & 0xFF) << 8);
        final int height = (data[14] & 0xFF) | ((data[15] & 0xFF) << 8);
        final int pixelDepth = data[16] & 0xFF;
        final int descriptor = data[17] & 0xFF;
        ImageDecodingLimit.require(width, height);

        final int colorMapBytes = colorMapType == 1 ? ((colorMapDepth + 7) / 8) * colorMapLength : 0;
        int pos = 18 + idLength + colorMapBytes;
        if (pos > data.length) {
            throw new IllegalArgumentException("Truncated TGA metadata");
        }
        int[] palette = null;
        if (colorMapType == 1 && colorMapLength > 0) {
            final int mapBpp = (colorMapDepth + 7) / 8;
            final int mapStart = 18 + idLength;
            palette = new int[colorMapLength];
            for (int i = 0; i < colorMapLength; i++) {
                palette[i] = readPixel(data, mapStart + i * mapBpp, mapBpp, colorMapDepth);
            }
        } else if (imageType == 1 || imageType == 9) {
            throw new IllegalArgumentException("Color-mapped TGA missing palette");
        }

        final int bpp = Math.max(1, (pixelDepth + 7) / 8);
        final boolean rle = imageType == 9 || imageType == 10 || imageType == 11;
        final boolean mapped = imageType == 1 || imageType == 9;
        final boolean grayscale = imageType == 3 || imageType == 11;
        if (!mapped && !grayscale && imageType != 2 && imageType != 10) {
            throw new IllegalArgumentException("Unsupported TGA image type: " + imageType);
        }

        final int totalPixels = width * height;
        final int[] argb = new int[totalPixels];
        int pixelIndex = 0;
        while (pixelIndex < totalPixels && pos < data.length) {
            if (rle) {
                final int header = data[pos++] & 0xFF;
                final int runLength = (header & 0x7F) + 1;
                if ((header & 0x80) != 0) {
                    if (pos + bpp > data.length) {
                        throw new IllegalArgumentException("Truncated TGA RLE packet");
                    }
                    final int color = decodeSample(data, pos, bpp, pixelDepth, grayscale, palette, colorMapOrigin);
                    pos += bpp;
                    for (int i = 0; i < runLength && pixelIndex < totalPixels; i++) {
                        argb[pixelIndex++] = color;
                    }
                } else {
                    for (int i = 0; i < runLength && pixelIndex < totalPixels; i++) {
                        if (pos + bpp > data.length) {
                            throw new IllegalArgumentException("Truncated TGA raw packet");
                        }
                        argb[pixelIndex++] = decodeSample(data, pos, bpp, pixelDepth, grayscale, palette, colorMapOrigin);
                        pos += bpp;
                    }
                }
            } else {
                if (pos + bpp > data.length) {
                    throw new IllegalArgumentException("Truncated TGA pixel data");
                }
                argb[pixelIndex++] = decodeSample(data, pos, bpp, pixelDepth, grayscale, palette, colorMapOrigin);
                pos += bpp;
            }
        }
        if (pixelIndex < totalPixels) {
            throw new IllegalArgumentException("Incomplete TGA pixel data");
        }

        final boolean topOrigin = (descriptor & 0x20) != 0;
        final boolean rightOrigin = (descriptor & 0x10) != 0;
        final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            final int dstY = topOrigin ? y : (height - 1 - y);
            for (int x = 0; x < width; x++) {
                final int dstX = rightOrigin ? (width - 1 - x) : x;
                image.setRGB(dstX, dstY, argb[y * width + x]);
            }
        }
        return image;
    }

    private static int decodeSample(final byte[] data, final int pos, final int bytesPerPixel, final int depth, final boolean grayscale, final int[] palette, final int colorMapOrigin) {
        if (palette != null) {
            int idx = 0;
            for (int i = 0; i < bytesPerPixel; i++) {
                idx |= (data[pos + i] & 0xFF) << (8 * i);
            }
            final int adjusted = idx - colorMapOrigin;
            return adjusted >= 0 && adjusted < palette.length ? palette[adjusted] : 0;
        }
        if (grayscale) {
            final int v = data[pos] & 0xFF;
            final int a = bytesPerPixel >= 2 ? (data[pos + 1] & 0xFF) : 0xFF;
            return (a << 24) | (v << 16) | (v << 8) | v;
        }
        return readPixel(data, pos, bytesPerPixel, depth);
    }

    private static int readPixel(final byte[] data, final int pos, final int bytesPerPixel, final int depth) {
        if (bytesPerPixel == 4) {
            final int b = data[pos] & 0xFF;
            final int g = data[pos + 1] & 0xFF;
            final int r = data[pos + 2] & 0xFF;
            final int a = data[pos + 3] & 0xFF;
            return (a << 24) | (r << 16) | (g << 8) | b;
        } else if (bytesPerPixel == 3) {
            final int b = data[pos] & 0xFF;
            final int g = data[pos + 1] & 0xFF;
            final int r = data[pos + 2] & 0xFF;
            return (0xFF << 24) | (r << 16) | (g << 8) | b;
        } else if (bytesPerPixel == 2) {
            final int value = (data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8);
            final int r = ((value >> 10) & 0x1F) * 255 / 31;
            final int g = ((value >> 5) & 0x1F) * 255 / 31;
            final int b = (value & 0x1F) * 255 / 31;
            final int a = depth == 16 && (value & 0x8000) == 0 ? 0 : 0xFF;
            return (a << 24) | (r << 16) | (g << 8) | b;
        }
        final int v = data[pos] & 0xFF;
        return (0xFF << 24) | (v << 16) | (v << 8) | v;
    }

}
