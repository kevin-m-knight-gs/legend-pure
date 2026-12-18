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

import org.junit.Assert;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.Deflater;

public class TestDeflateEnvelope
{
    private static final String TRUNCATED = "Invalid payload: it ends before the deflate stream does";

    @Test
    public void testInflate()
    {
        for (int length : new int[]{0, 1, 100, 8191, 8192, 8193, 200_000})
        {
            byte[] random = new byte[length];
            new Random(length).nextBytes(random);
            byte[] zeros = new byte[length];
            for (byte[] data : new byte[][]{random, zeros})
            {
                byte[] canonical = CanonicalDeflater.deflate(data);
                Assert.assertArrayEquals(data, DeflateEnvelope.inflate(canonical, 0, canonical.length));

                // a stream from any encoder will do
                byte[] other = deflate(data, true);
                Assert.assertArrayEquals(data, DeflateEnvelope.inflate(other, 0, other.length));
            }
        }
    }

    @Test
    public void testInflateInsideArray()
    {
        byte[] data = "some text, some more text".getBytes(StandardCharsets.UTF_8);
        byte[] stream = CanonicalDeflater.deflate(data);
        byte[] array = new byte[stream.length + 7];
        Arrays.fill(array, (byte) 0x55);
        System.arraycopy(stream, 0, array, 3, stream.length);
        Assert.assertArrayEquals(data, DeflateEnvelope.inflate(array, 3, stream.length));
        assertInflateFails(trailing(1), array, 3, stream.length + 1);
        assertInflateFails(trailing(4), array, 3, stream.length + 4);
        assertInflateFails(TRUNCATED, array, 3, stream.length - 1);
    }

    @Test
    public void testBytesAfterStream()
    {
        byte[] stream = CanonicalDeflater.deflate("some text, some more text".getBytes(StandardCharsets.UTF_8));
        for (int count : new int[]{1, 2, 3, 4, 5, 8, 100, 10_000})
        {
            assertInflateFails(trailing(count), Arrays.copyOf(stream, stream.length + count));
        }

        // a second stream is no better than any other bytes
        byte[] twoStreams = Arrays.copyOf(stream, 2 * stream.length);
        System.arraycopy(stream, 0, twoStreams, stream.length, stream.length);
        assertInflateFails(trailing(stream.length), twoStreams);
    }

    @Test
    public void testTruncatedStream()
    {
        byte[] data = new byte[3000];
        new Random(7).nextBytes(data);
        Arrays.fill(data, 1000, 2000, (byte) 'x');
        byte[] stream = CanonicalDeflater.deflate(data);
        for (int length = 0; length < stream.length; length++)
        {
            assertInflateFails(TRUNCATED, stream, 0, length);
        }
    }

    @Test
    public void testInvalidStream()
    {
        // the first block has type 3, which there is not
        IllegalArgumentException e = Assert.assertThrows(IllegalArgumentException.class, () -> DeflateEnvelope.inflate(new byte[]{7, 0, 0}, 0, 3));
        Assert.assertTrue(e.getMessage(), e.getMessage().startsWith("Invalid payload: not a raw deflate stream"));

        // with a zlib wrapper, it is not a raw stream
        byte[] wrapped = deflate("some text, some more text".getBytes(StandardCharsets.UTF_8), false);
        Assert.assertThrows(IllegalArgumentException.class, () -> DeflateEnvelope.inflate(wrapped, 0, wrapped.length));

        // the failures do not affect what is inflated next
        byte[] data = {1, 2, 3};
        byte[] stream = CanonicalDeflater.deflate(data);
        Assert.assertArrayEquals(data, DeflateEnvelope.inflate(stream, 0, stream.length));
    }

    @Test
    public void testUncompressedCounterpart()
    {
        byte[] payload = "some text, some more text".getBytes(StandardCharsets.UTF_8);
        byte[] file = newFile(PeltFileType.MODULE_MANIFEST, 5, CanonicalDeflater.deflate(payload));
        byte[] copy = file.clone();
        Assert.assertArrayEquals(newFile(PeltFileType.MODULE_MANIFEST, 4, payload), getCounterpart(file));
        Assert.assertArrayEquals(copy, file);

        assertCounterpartFails("Invalid file: too short to have a header (length 0)", new byte[0]);
        assertCounterpartFails("Invalid file: too short to have a header (length 15)", Arrays.copyOf(file, 15));
        assertCounterpartFails("Invalid file type: not a PELT file", new byte[40]);
        assertCounterpartFails("Invalid file type: ELEMENT", newFile(PeltFileType.ELEMENT, 5, CanonicalDeflater.deflate(payload)));
        assertCounterpartFails("Invalid file version: expected 5, got 4", newFile(PeltFileType.MODULE_MANIFEST, 4, payload));
        assertCounterpartFails(TRUNCATED, Arrays.copyOf(file, 16));
        assertCounterpartFails(TRUNCATED, Arrays.copyOf(file, file.length - 1));
        assertCounterpartFails(trailing(1), Arrays.copyOf(file, file.length + 1));
    }

    private static byte[] getCounterpart(byte[] file)
    {
        return DeflateEnvelope.getUncompressedCounterpart(file, type -> type != PeltFileType.ELEMENT, 5, 4, 16);
    }

    private static byte[] newFile(PeltFileType type, int version, byte[] payload)
    {
        return ByteBuffer.allocate(16 + payload.length).putLong(type.getSignature()).putInt(version).putInt(99).put(payload).array();
    }

    private static byte[] deflate(byte[] data, boolean raw)
    {
        Deflater deflater = new Deflater(Deflater.BEST_SPEED, raw);
        try
        {
            deflater.setInput(data);
            deflater.finish();
            byte[] buffer = new byte[data.length + 1000];
            int length = deflater.deflate(buffer);
            Assert.assertTrue(deflater.finished());
            return Arrays.copyOf(buffer, length);
        }
        finally
        {
            deflater.end();
        }
    }

    private static String trailing(int count)
    {
        return "Invalid payload: there are bytes after the end of the deflate stream (count " + count + ")";
    }

    private static void assertInflateFails(String expectedMessage, byte[] data)
    {
        assertInflateFails(expectedMessage, data, 0, data.length);
    }

    private static void assertInflateFails(String expectedMessage, byte[] data, int offset, int length)
    {
        IllegalArgumentException e = Assert.assertThrows(IllegalArgumentException.class, () -> DeflateEnvelope.inflate(data, offset, length));
        Assert.assertEquals(expectedMessage, e.getMessage());
    }

    private static void assertCounterpartFails(String expectedMessage, byte[] file)
    {
        IllegalArgumentException e = Assert.assertThrows(IllegalArgumentException.class, () -> getCounterpart(file));
        Assert.assertEquals(expectedMessage, e.getMessage());
    }
}
