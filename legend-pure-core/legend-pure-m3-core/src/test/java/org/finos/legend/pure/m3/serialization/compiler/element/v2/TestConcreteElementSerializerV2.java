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

package org.finos.legend.pure.m3.serialization.compiler.element.v2;

import org.eclipse.collections.api.list.ListIterable;
import org.finos.legend.pure.m3.navigation.M3Paths;
import org.finos.legend.pure.m3.navigation.PackageableElement.PackageableElement;
import org.finos.legend.pure.m3.serialization.compiler.CanonicalDeflater;
import org.finos.legend.pure.m3.serialization.compiler.element.AbstractTestConcreteElementSerializerExtension;
import org.finos.legend.pure.m3.serialization.compiler.element.ConcreteElementSerializer;
import org.finos.legend.pure.m3.serialization.compiler.element.ConcreteElementSerializerExtension;
import org.finos.legend.pure.m3.serialization.compiler.element.v1.ConcreteElementSerializerV1;
import org.finos.legend.pure.m3.serialization.compiler.reference.ReferenceIdProvider;
import org.finos.legend.pure.m3.serialization.compiler.reference.ReferenceIdProviders;
import org.finos.legend.pure.m3.serialization.compiler.strings.StringIndexer;
import org.finos.legend.pure.m3.tools.GraphTools;
import org.finos.legend.pure.m4.coreinstance.CoreInstance;
import org.junit.Assert;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

public class TestConcreteElementSerializerV2 extends AbstractTestConcreteElementSerializerExtension
{
    @Override
    protected ConcreteElementSerializerExtension getExtension()
    {
        return new ConcreteElementSerializerV2();
    }

    @Test
    public void testPayloadIsDeflatedV1Payload()
    {
        // The V2 payload is the V1 payload as raw deflate from the canonical encoder, so that it depends on the V1
        // payload alone, wherever it is written
        ConcreteElementSerializerV1 v1 = new ConcreteElementSerializerV1();
        ConcreteElementSerializerV2 v2 = new ConcreteElementSerializerV2();
        StringIndexer stringIndexer = StringIndexer.defaultStringIndexer();
        ReferenceIdProvider referenceIdProvider = ReferenceIdProviders.builder()
                .withAvailableExtensions()
                .withProcessorSupport(processorSupport)
                .build()
                .provider();

        ListIterable<? extends CoreInstance> elements = GraphTools.getTopLevelAndPackagedElements(processorSupport)
                .select(e -> e.getSourceInformation() != null)
                .toList();
        Assert.assertNotEquals(0, elements.size());

        for (CoreInstance element : elements)
        {
            String path = PackageableElement.getUserPathForPackageableElement(element);

            ByteArrayOutputStream v1Stream = new ByteArrayOutputStream();
            v1.serialize(v1Stream, element, stringIndexer, referenceIdProvider, processorSupport);

            ByteArrayOutputStream v2Stream = new ByteArrayOutputStream();
            v2.serialize(v2Stream, element, stringIndexer, referenceIdProvider, processorSupport);

            Assert.assertArrayEquals(path, CanonicalDeflater.deflate(v1Stream.toByteArray()), v2Stream.toByteArray());
        }
    }

    @Test
    public void testUncompressedCounterpart()
    {
        ConcreteElementSerializer serializer = ConcreteElementSerializer.builder(processorSupport).withLoadedExtensions().build();
        ListIterable<? extends CoreInstance> elements = GraphTools.getTopLevelAndPackagedElements(processorSupport)
                .select(e -> e.getSourceInformation() != null)
                .toList();
        Assert.assertNotEquals(0, elements.size());
        for (CoreInstance element : elements)
        {
            String path = PackageableElement.getUserPathForPackageableElement(element);
            Assert.assertArrayEquals(path, serialize(serializer, element, 1), ConcreteElementSerializerV2.getUncompressedCounterpart(serialize(serializer, element, 2)));
        }
    }

    @Test
    public void testInvalidEnvelope()
    {
        ConcreteElementSerializer serializer = ConcreteElementSerializer.builder(processorSupport).withLoadedExtensions().build();
        CoreInstance element = runtime.getCoreInstance(M3Paths.Class);
        byte[] v1 = serialize(serializer, element, 1);
        byte[] v2 = serialize(serializer, element, 2);

        // the deserializer does not notice a byte after the payload
        byte[] extraByte = Arrays.copyOf(v2, v2.length + 1);
        Assert.assertEquals(
                serializer.getDeserializer().deserialize(new ByteArrayInputStream(v2)),
                serializer.getDeserializer().deserialize(new ByteArrayInputStream(extraByte)));
        assertNoUncompressedCounterpart("Invalid payload: there are bytes after the end of the deflate stream (count 1)", extraByte);

        assertNoUncompressedCounterpart("Invalid payload: it ends before the deflate stream does", Arrays.copyOf(v2, v2.length - 1));
        assertNoUncompressedCounterpart("Invalid file version: expected 2, got 1", v1);
    }

    private static void assertNoUncompressedCounterpart(String expectedMessage, byte[] file)
    {
        IllegalArgumentException e = Assert.assertThrows(IllegalArgumentException.class, () -> ConcreteElementSerializerV2.getUncompressedCounterpart(file));
        Assert.assertEquals(expectedMessage, e.getMessage());
    }

    private static byte[] serialize(ConcreteElementSerializer serializer, CoreInstance element, int version)
    {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        serializer.serialize(stream, element, version, 1);
        return stream.toByteArray();
    }
}
