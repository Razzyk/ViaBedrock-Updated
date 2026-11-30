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

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

final class PngZlibChecksum {

    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int IHDR = 0x49484452;
    private static final int IDAT = 0x49444154;
    private static final int IEND = 0x49454E44;

    private PngZlibChecksum() {
    }

    static byte[] repair(final byte[] png) {
        if (png == null || png.length < 33 || !Arrays.equals(png, 0, SIGNATURE.length, SIGNATURE, 0, SIGNATURE.length)) {
            return null;
        }
        final ByteBuffer buffer = ByteBuffer.wrap(png);
        buffer.position(SIGNATURE.length);
        final ByteArrayOutputStream zlib = new ByteArrayOutputStream();
        long maxRawBytes = -1L;
        int firstIdat = -1;
        int afterIdat = -1;
        while (buffer.remaining() >= 12) {
            final int start = buffer.position();
            final int length = buffer.getInt();
            final int type = buffer.getInt();
            if (length < 0 || length > buffer.remaining() - 4) {
                return null;
            }
            if (type == IHDR && length >= 13) {
                final long width = Integer.toUnsignedLong(buffer.getInt(start + 8));
                final long height = Integer.toUnsignedLong(buffer.getInt(start + 12));
                ImageDecodingLimit.require(width, height);
                maxRawBytes = height * (width * 8L + 2L) + 8L;
            } else if (type == IDAT) {
                if (maxRawBytes < 0L || (firstIdat >= 0 && afterIdat != start)) {
                    return null;
                }
                if (firstIdat < 0) {
                    firstIdat = start;
                }
                zlib.write(png, start + 8, length);
                afterIdat = start + 12 + length;
            }
            buffer.position(start + 12 + length);
            if (type == IEND) {
                break;
            }
        }
        if (firstIdat < 0) {
            return null;
        }

        final byte[] stream = zlib.toByteArray();
        if (stream.length < 6 || (stream[0] & 0x0F) != 8 || (stream[1] & 0x20) != 0 || (((stream[0] & 0xFF) << 8) | (stream[1] & 0xFF)) % 31 != 0) {
            return null;
        }

        final Adler32 adler = new Adler32();
        final long end;
        final Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(stream, 2, stream.length - 2);
            final byte[] chunk = new byte[64 * 1024];
            long total = 0L;
            while (!inflater.finished()) {
                final int read = inflater.inflate(chunk);
                if (read == 0 && !inflater.finished()) {
                    return null;
                }
                total += read;
                if (total > maxRawBytes) {
                    return null;
                }
                adler.update(chunk, 0, read);
            }
            end = 2L + inflater.getBytesRead();
        } catch (final DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
        if (end + 4L > stream.length) {
            return null;
        }
        final int checksum = (int) adler.getValue();
        if (ByteBuffer.wrap(stream, (int) end, 4).getInt() == checksum) {
            return null;
        }

        final ByteBuffer data = ByteBuffer.allocate((int) end + 4).put(stream, 0, (int) end).putInt(checksum);
        final CRC32 crc = new CRC32();
        crc.update(ByteBuffer.allocate(4).putInt(IDAT).array());
        crc.update(data.array());
        final ByteBuffer repaired = ByteBuffer.allocate(firstIdat + 12 + data.capacity() + png.length - afterIdat);
        repaired.put(png, 0, firstIdat);
        repaired.putInt(data.capacity()).putInt(IDAT).put(data.array()).putInt((int) crc.getValue());
        repaired.put(png, afterIdat, png.length - afterIdat);
        return repaired.array();
    }

}
