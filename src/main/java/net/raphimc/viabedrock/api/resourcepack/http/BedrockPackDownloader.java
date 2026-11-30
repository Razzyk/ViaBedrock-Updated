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
package net.raphimc.viabedrock.api.resourcepack.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

public class BedrockPackDownloader {

    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_REDIRECTS = 5;
    private static final long MAX_DOWNLOAD_BYTES = 512L * 1024L * 1024L; // 512 MiB

    private final URL url;

    public BedrockPackDownloader(final URL url) {
        this.url = url;
    }

    public int getContentLength() throws IOException {
        final HttpURLConnection connection = this.openWithRedirects("HEAD");
        try {
            final long length = connection.getContentLengthLong();
            if (length < 0L || length > Integer.MAX_VALUE) {
                throw new IOException("Content-Length is not set or out of range: " + length);
            }
            return (int) length;
        } finally {
            connection.disconnect();
        }
    }

    public byte[] download() throws IOException {
        IOException lastError = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            final HttpURLConnection connection;
            try {
                connection = this.openWithRedirects("GET");
            } catch (final HttpStatusException e) {
                if (e.statusCode() >= 400 && e.statusCode() < 500 && e.statusCode() != 408 && e.statusCode() != 429) {
                    throw e;
                }
                lastError = e;
                continue;
            } catch (final IOException e) {
                lastError = e;
                continue;
            }
            try {
                final long contentLength = connection.getContentLengthLong();
                if (contentLength > MAX_DOWNLOAD_BYTES) {
                    throw new IOException("Resource pack exceeds maximum download size: " + contentLength);
                }
                try (InputStream rawStream = connection.getInputStream();
                     InputStream stream = wrapContentEncoding(rawStream, connection.getContentEncoding())) {
                    return readBounded(stream, MAX_DOWNLOAD_BYTES);
                }
            } catch (final IOException e) {
                lastError = e;
            } finally {
                connection.disconnect();
            }
        }
        throw lastError != null ? lastError : new IOException("Failed to download resource pack from " + this.url);
    }

    private HttpURLConnection openWithRedirects(final String method) throws IOException {
        URL currentUrl = this.url;
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            final String protocol = currentUrl.getProtocol();
            if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
                throw new IOException("Unsupported resource pack URL scheme: " + protocol);
            }
            final HttpURLConnection connection = createConnection(currentUrl);
            connection.setRequestMethod(method);
            connection.connect();
            final int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_MOVED_PERM
                || status == HttpURLConnection.HTTP_MOVED_TEMP
                || status == HttpURLConnection.HTTP_SEE_OTHER
                || status == 307
                || status == 308) {
                final String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new IOException("HTTP redirect " + status + " missing Location header");
                }
                currentUrl = new URL(currentUrl, location);
                continue;
            }
            if (status / 100 != 2) {
                connection.disconnect();
                throw new HttpStatusException(status);
            }
            return connection;
        }
        throw new IOException("Too many HTTP redirects while downloading " + this.url);
    }

    private static HttpURLConnection createConnection(final URL targetUrl) throws IOException {
        final HttpURLConnection connection = (HttpURLConnection) targetUrl.openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setDoInput(true);
        connection.setDoOutput(false);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept-Encoding", "identity");
        connection.setRequestProperty("Accept", "*/*");
        connection.setRequestProperty("User-Agent", "libhttpclient/1.0.0.0");
        connection.setRequestProperty("Cache-Control", "no-cache");
        return connection;
    }

    private static InputStream wrapContentEncoding(final InputStream stream, final String encoding) throws IOException {
        if (encoding == null || encoding.isEmpty()) {
            return stream;
        }
        final String normalized = encoding.trim().toLowerCase(Locale.ROOT);
        if ("gzip".equals(normalized) || "x-gzip".equals(normalized)) {
            return new GZIPInputStream(stream);
        } else if ("deflate".equals(normalized)) {
            return new InflaterInputStream(stream);
        }
        return stream;
    }

    private static byte[] readBounded(final InputStream input, final long maxBytes) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[16384];
        long total = 0L;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("Resource pack download exceeded maximum allowed size (" + maxBytes + " bytes)");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static final class HttpStatusException extends IOException {

        private final int statusCode;

        private HttpStatusException(final int statusCode) {
            super("HTTP response code: " + statusCode);
            this.statusCode = statusCode;
        }

        private int statusCode() {
            return this.statusCode;
        }

    }

}
