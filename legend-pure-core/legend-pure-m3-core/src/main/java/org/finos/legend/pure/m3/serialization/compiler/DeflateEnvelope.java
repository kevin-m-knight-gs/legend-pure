// Copyright 2026 Goldman Sachs
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package org.finos.legend.pure.m3.serialization.compiler;

import org.finos.legend.pure.m3.tools.CompressorPool;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.Predicate;
import java.util.zip.DataFormatException;

/**
 * The envelope of PELT files that are compressed: a header, and then the payload as exactly one raw deflate stream
 * (RFC 1951), which ends exactly at the end of the file.
 * <p>
 * Reading a file does not check its envelope, since a reader stops at the end of the deflate stream and does not notice
 * any bytes after it. This is for the serializer extensions that compress, which use it to give tests and tools a way to
 * check the files that they write.
 */
public final class DeflateEnvelope
{
    // Every PELT file starts with its signature and then its version
    private static final int VERSION_OFFSET = Long.BYTES;
    private static final int MIN_HEADER_LENGTH = VERSION_OFFSET + Integer.BYTES;

    private DeflateEnvelope()
    {
    }

    /**
     * Get the uncompressed counterpart of a compressed file: the same header, but with the version that does not
     * compress, and then the payload inflated.
     *
     * @param file                file bytes
     * @param typePredicate       accepts the types of files that the version writes
     * @param version             version that compresses
     * @param uncompressedVersion version that writes the same payload without compressing it
     * @param headerLength        length of the header
     * @return bytes of the uncompressed counterpart
     * @throws IllegalArgumentException if the file is not of the right type and version, or if its payload is not exactly
     *                                  one raw deflate stream that ends at the end of the file
     */
    public static byte[] getUncompressedCounterpart(byte[] file, Predicate<? super PeltFileType> typePredicate, int version, int uncompressedVersion, int headerLength)
    {
        if (file.length < Math.max(headerLength, MIN_HEADER_LENGTH))
        {
            throw new IllegalArgumentException("Invalid file: too short to have a header (length " + file.length + ")");
        }
        ByteBuffer header = ByteBuffer.wrap(file);
        PeltFileType type = PeltFileType.fromSignature(header.getLong(0));
        if ((type == null) || !typePredicate.test(type))
        {
            throw new IllegalArgumentException("Invalid file type: " + ((type == null) ? "not a PELT file" : type));
        }
        int fileVersion = header.getInt(VERSION_OFFSET);
        if (fileVersion != version)
        {
            throw new IllegalArgumentException("Invalid file version: expected " + version + ", got " + fileVersion);
        }

        byte[] payload = inflate(file, headerLength, file.length - headerLength);
        byte[] counterpart = Arrays.copyOf(file, headerLength + payload.length);
        ByteBuffer.wrap(counterpart).putInt(VERSION_OFFSET, uncompressedVersion);
        System.arraycopy(payload, 0, counterpart, headerLength, payload.length);
        return counterpart;
    }

    /**
     * Inflate {@code length} bytes of {@code data}, starting at {@code offset}, which must be exactly one raw deflate
     * stream.
     *
     * @param data   array holding the bytes to inflate
     * @param offset index of the first byte to inflate
     * @param length number of bytes to inflate
     * @return the inflated bytes
     * @throws IllegalArgumentException if the bytes are not exactly one raw deflate stream: if they are not valid, if
     *                                  they end before the stream does, or if there are any after it
     */
    public static byte[] inflate(byte[] data, int offset, int length)
    {
        try (CompressorPool.CloseableInflater inflater = CompressorPool.getInstance().borrowInflater(true))
        {
            inflater.setInput(data, offset, length);
            ByteArrayOutputStream inflated = new ByteArrayOutputStream(Math.max(32, length));
            byte[] buffer = new byte[8192];
            while (!inflater.finished())
            {
                int count = inflater.inflate(buffer);
                if ((count == 0) && !inflater.finished())
                {
                    // there is room in the buffer, so the inflater has run out of input
                    throw new IllegalArgumentException("Invalid payload: it ends before the deflate stream does");
                }
                inflated.write(buffer, 0, count);
            }
            if (inflater.getRemaining() > 0)
            {
                throw new IllegalArgumentException("Invalid payload: there are bytes after the end of the deflate stream (count " + inflater.getRemaining() + ")");
            }
            return inflated.toByteArray();
        }
        catch (DataFormatException e)
        {
            throw new IllegalArgumentException("Invalid payload: not a raw deflate stream" + ((e.getMessage() == null) ? "" : (" (" + e.getMessage() + ")")), e);
        }
    }
}
