// Copyright 2023 Goldman Sachs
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

package org.finos.legend.pure.m3.tests.elements.relation;

import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.list.ListIterable;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.extension.Stereotype;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.extension.TaggedValue;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.function.ConcreteFunctionDefinition;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.relation.Column;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.relation.RelationType;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.FunctionType;
import org.finos.legend.pure.m3.navigation.M3Paths;
import org.finos.legend.pure.m3.navigation.function.Function;
import org.finos.legend.pure.m3.navigation.generictype.GenericType;
import org.finos.legend.pure.m3.navigation.generictype.match.GenericTypeMatch;
import org.finos.legend.pure.m3.navigation.generictype.match.ParameterMatchBehavior;
import org.finos.legend.pure.m3.navigation.relation._RelationType;
import org.finos.legend.pure.m3.tests.AbstractPureTestWithCoreCompiled;
import org.finos.legend.pure.m4.coreinstance.CoreInstance;
import org.finos.legend.pure.m4.exception.PureCompilationException;
import org.junit.After;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.function.BiPredicate;
import java.util.regex.Pattern;

public class TestRelationType extends AbstractPureTestWithCoreCompiled
{
    @BeforeClass
    public static void setUp()
    {
        setUpRuntime();
    }

    @After
    public void clearRuntime()
    {
        runtime.delete("fromString.pure");
        runtime.compile();
    }

    @Test
    public void testSimpleColumnWithTypeSuccess()
    {
        compileTestSource("fromString.pure",
                "function test():meta::pure::metamodel::relation::Relation<(name:Number[0..1])>[1]\n" +
                        "{\n" +
                        "   @meta::pure::metamodel::relation::Relation<(name:Integer[1])>;\n" +
                        "}");
    }

    @Test
    public void testSimpleColumnWithTypeFailing()
    {
        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure",
                "function test():meta::pure::metamodel::relation::Relation<(name:Integer[1])>[1]\n" +
                        "{\n" +
                        "   @meta::pure::metamodel::relation::Relation<(name:Number[1])>;\n" +
                        "}")
        );

        assertPureException(
                PureCompilationException.class,
                "Return type error in function 'test'; found: meta::pure::metamodel::relation::Relation<(name:Number[1])>; expected: meta::pure::metamodel::relation::Relation<(name:Integer[1])>",
                e);
    }

    @Test
    public void testSimpleColumnWithMultiplicityFailing()
    {
        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure",
                "function test():meta::pure::metamodel::relation::Relation<(name:Number[1])>[1]\n" +
                        "{\n" +
                        "   @meta::pure::metamodel::relation::Relation<(name:Integer[0..1])>;\n" +
                        "}")
        );

        assertPureException(
                PureCompilationException.class,
                "Return type error in function 'test'; found: meta::pure::metamodel::relation::Relation<(name:Integer)>; expected: meta::pure::metamodel::relation::Relation<(name:Number[1])>",
                e);
    }

    @Test
    public void testMerge()
    {
        compileTestSource("fromString.pure",
                "Primitive Varchar(x:Integer[1]) extends String\n" +
                        "[\n" +
                        "  $this->length() <= $x\n" +
                        "]" +
                        "function func1():meta::pure::metamodel::relation::Relation<(num:Number[1], other:Varchar(222))>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}" +
                        "function func2():meta::pure::metamodel::relation::Relation<(num:Number[1], other:Varchar(222))>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fType1 = (FunctionType) Function.computeFunctionType(runtime.getFunction("func1__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fType2 = (FunctionType) Function.computeFunctionType(runtime.getFunction("func2__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertEquals("(num:Number[1], other:Varchar(222))", GenericType.print(_RelationType.merge(fType1._returnType()._typeArguments().getFirst(), fType2._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
    }

    @Test
    public void testMergeWithAnnotatedColumns()
    {
        compileTestSource("fromString.pure",
                "Profile test::doc\n" +
                        "{\n" +
                        "  stereotypes: [s1, s2];\n" +
                        "  tags: [t1, t2, t3];\n" +
                        "}\n" +
                        "function func1():Any[1]\n" +
                        "{\n" +
                        "   ~<<test::doc.s1>> {test::doc.t1 = 'one', test::doc.t2 = 'two'} b:Integer[1];\n" +
                        "}\n" +
                        "function func2():Any[1]\n" +
                        "{\n" +
                        "   ~<<test::doc.s1, test::doc.s2>> {test::doc.t2 = 'other', test::doc.t3 = 'three'} b:Integer[1];\n" +
                        "}");
        // the ColSpec's type argument is a relation type whose single column carries the annotations
        org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.generics.GenericType relationType1 = ((ConcreteFunctionDefinition<?>) runtime.getFunction("func1__Any_1_"))._expressionSequence().getLast()._genericType()._typeArguments().getFirst();
        org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.generics.GenericType relationType2 = ((ConcreteFunctionDefinition<?>) runtime.getFunction("func2__Any_1_"))._expressionSequence().getLast()._genericType()._typeArguments().getFirst();
        org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.generics.GenericType merged = _RelationType.merge(relationType1, relationType2, true, runtime.getProcessorSupport());
        Column<?, ?> column = ((RelationType<?>) merged._rawType())._columns().getOnly();
        // stereotypes are de-duplicated by identity, tagged values by tag (the first occurrence wins)
        Assert.assertEquals(Lists.mutable.with("s1", "s2"), column._stereotypes().collect(Stereotype::_value).toList());
        Assert.assertEquals(Lists.mutable.with("t1", "t2", "t3"), column._taggedValues().collect(tv -> tv._tag()._value()).toList());
        Assert.assertEquals(Lists.mutable.with("one", "two", "three"), column._taggedValues().collect(TaggedValue::_value).toList());
    }

    @Test
    public void testConcatenateStringVsVarcharWithSize()
    {
        compileTestSource("fromString.pure",
                "Primitive Varchar(x:Integer[1]) extends String\n" +
                        "[\n" +
                        "  $this->length() <= $x\n" +
                        "]\n" +
                        "function funcStrOne():meta::pure::metamodel::relation::Relation<(name:String[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}\n" +
                        "function funcVarchar255():meta::pure::metamodel::relation::Relation<(name:Varchar(255)[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fTypeStr = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcStrOne__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fTypeVarchar = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcVarchar255__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertTrue(
                "String[1] and Varchar(255)[1] columns should be concatenatable",
                _RelationType.canConcatenate(
                        fTypeStr._returnType()._typeArguments().getFirst(),
                        fTypeVarchar._returnType()._typeArguments().getFirst(),
                        runtime.getProcessorSupport())
        );
        Assert.assertTrue(
                "canConcatenate should be symmetric for String[1] and Varchar(255)[1]",
                _RelationType.canConcatenate(
                        fTypeVarchar._returnType()._typeArguments().getFirst(),
                        fTypeStr._returnType()._typeArguments().getFirst(),
                        runtime.getProcessorSupport())
        );
    }

    @Test
    public void testMergeStringVsVarcharColumns()
    {
        compileTestSource("fromString.pure",
                "Primitive Varchar(x:Integer[1]) extends String\n" +
                        "[\n" +
                        "  $this->length() <= $x\n" +
                        "]\n" +
                        "function funcStr():meta::pure::metamodel::relation::Relation<(name:String[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}\n" +
                        "function funcVarchar():meta::pure::metamodel::relation::Relation<(name:Varchar(10)[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fTypeStr = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcStr__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fTypeVarchar = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcVarchar__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertEquals(
                "String[1] merged with Varchar(10) should coerce to String",
                "(name:String[1])",
                GenericType.print(_RelationType.merge(fTypeStr._returnType()._typeArguments().getFirst(), fTypeVarchar._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
        Assert.assertEquals(
                "merge should be symmetric for String[1] and Varchar(10)",
                "(name:String[1])",
                GenericType.print(_RelationType.merge(fTypeVarchar._returnType()._typeArguments().getFirst(), fTypeStr._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
    }

    @Test
    public void testConcatenateSiblingPrimitivesPickBestCommonType()
    {
        compileTestSource("fromString.pure",
                "function funcInt():meta::pure::metamodel::relation::Relation<(val:Integer[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}\n" +
                        "function funcFloat():meta::pure::metamodel::relation::Relation<(val:Float[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fTypeInt = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcInt__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fTypeFloat = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcFloat__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertTrue(
                "Integer[1] and Float[1] columns share Number and should be concatenatable",
                _RelationType.canConcatenate(
                        fTypeInt._returnType()._typeArguments().getFirst(),
                        fTypeFloat._returnType()._typeArguments().getFirst(),
                        runtime.getProcessorSupport()));
        Assert.assertEquals(
                "Integer[1] merged with Float[1] should coerce to Number",
                "(val:Number[1])",
                GenericType.print(_RelationType.merge(fTypeInt._returnType()._typeArguments().getFirst(), fTypeFloat._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
    }

    @Test
    public void testConcatenateDifferentMultiplicities()
    {
        compileTestSource("fromString.pure",
                "function funcReq():meta::pure::metamodel::relation::Relation<(val:Integer[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}\n" +
                        "function funcOpt():meta::pure::metamodel::relation::Relation<(val:Integer[0..1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fTypeReq = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcReq__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fTypeOpt = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcOpt__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertTrue(
                "Integer[1] and Integer[0..1] columns should be concatenatable",
                _RelationType.canConcatenate(
                        fTypeReq._returnType()._typeArguments().getFirst(),
                        fTypeOpt._returnType()._typeArguments().getFirst(),
                        runtime.getProcessorSupport()));
        Assert.assertEquals(
                "Integer[1] merged with Integer[0..1] should widen to the min-subsuming multiplicity Integer[0..1]",
                "(val:Integer)",
                GenericType.print(_RelationType.merge(fTypeReq._returnType()._typeArguments().getFirst(), fTypeOpt._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
    }

    @Test
    public void testConcatenateDifferentVarcharSizes()
    {
        compileTestSource("fromString.pure",
                "Primitive Varchar(x:Integer[1]) extends String\n" +
                        "[\n" +
                        "  $this->length() <= $x\n" +
                        "]\n" +
                        "function funcV10():meta::pure::metamodel::relation::Relation<(name:Varchar(10)[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}\n" +
                        "function funcV50():meta::pure::metamodel::relation::Relation<(name:Varchar(50)[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fTypeV10 = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcV10__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fTypeV50 = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcV50__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertTrue(
                "Varchar(10)[1] and Varchar(50)[1] columns should be concatenatable",
                _RelationType.canConcatenate(
                        fTypeV10._returnType()._typeArguments().getFirst(),
                        fTypeV50._returnType()._typeArguments().getFirst(),
                        runtime.getProcessorSupport()));
        Assert.assertEquals(
                "Varchar(10)[1] merged with Varchar(50)[1] keeps the common raw type Varchar but drops the differing length",
                "(name:Varchar[1])",
                GenericType.print(_RelationType.merge(fTypeV10._returnType()._typeArguments().getFirst(), fTypeV50._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
        Assert.assertEquals(
                "merge should be symmetric for Varchar(10)[1] and Varchar(50)[1]",
                "(name:Varchar[1])",
                GenericType.print(_RelationType.merge(fTypeV50._returnType()._typeArguments().getFirst(), fTypeV10._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
    }

    @Test
    public void testConcatenateWidensTypeAndMultiplicityTogether()
    {
        compileTestSource("fromString.pure",
                "function funcIntReq():meta::pure::metamodel::relation::Relation<(val:Integer[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}\n" +
                        "function funcFloatOpt():meta::pure::metamodel::relation::Relation<(val:Float[0..1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fTypeIntReq = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcIntReq__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fTypeFloatOpt = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcFloatOpt__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertTrue(
                "Integer[1] and Float[0..1] columns should be concatenatable",
                _RelationType.canConcatenate(
                        fTypeIntReq._returnType()._typeArguments().getFirst(),
                        fTypeFloatOpt._returnType()._typeArguments().getFirst(),
                        runtime.getProcessorSupport()));
        Assert.assertEquals(
                "Integer[1] merged with Float[0..1] should widen both the type (Number) and the multiplicity ([0..1])",
                "(val:Number)",
                GenericType.print(_RelationType.merge(fTypeIntReq._returnType()._typeArguments().getFirst(), fTypeFloatOpt._returnType()._typeArguments().getFirst(), true, runtime.getProcessorSupport()), processorSupport));
    }

    @Test
    public void testConcatenateUnrelatedTypesStillFails()
    {
        compileTestSource("fromString.pure",
                "function funcInt():meta::pure::metamodel::relation::Relation<(val:Integer[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}\n" +
                        "function funcStr():meta::pure::metamodel::relation::Relation<(val:String[1])>[0..1]\n" +
                        "{\n" +
                        "   [];\n" +
                        "}");
        FunctionType fTypeInt = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcInt__Relation_$0_1$_"), runtime.getProcessorSupport());
        FunctionType fTypeStr = (FunctionType) Function.computeFunctionType(runtime.getFunction("funcStr__Relation_$0_1$_"), runtime.getProcessorSupport());
        Assert.assertFalse(
                "Integer[1] and String[1] columns have only Any in common and must not be concatenatable",
                _RelationType.canConcatenate(
                        fTypeInt._returnType()._typeArguments().getFirst(),
                        fTypeStr._returnType()._typeArguments().getFirst(),
                        runtime.getProcessorSupport()));
    }

    @Test
    public void testNamedColumnsCovariant()
    {
        String target = "(a:Number, b:String)";
        ListIterable<String> compatible = Lists.fixedSize.with("(a:Number, b:String)", "(a:Integer, b:String)", "(b:String, a:Integer)", "(a:Integer, b:String, c:Date)", "(c:Date, b:String, a:Integer)");
        ListIterable<String> notCompatible = Lists.fixedSize.with("(a:Any, b:String)", "(a:String, b:String)", "(a:Integer, b:Integer)", "(a:Integer, c:String)", "(c:Integer, d:String)", "(a:Integer)", "(b:String)");
        assertIsCompatibleWith(target, true, compatible, notCompatible);
        assertMatches(target, true, compatible, notCompatible);
    }

    @Test
    public void testNamedColumnsContravariant()
    {
        String target = "(a:Number, b:String)";
        ListIterable<String> compatible = Lists.fixedSize.with("(a:Number, b:String)", "(a:Any, b:String)", "(b:String, a:Any)", "(a:Number)", "(a:Any)", "(b:String)");
        ListIterable<String> notCompatible = Lists.fixedSize.with("(a:Integer, b:String)", "(a:String, b:String)", "(a:Number, b:Integer)", "(a:Number, c:String)", "(a:Integer)", "(c:Number)", "(a:Number, b:String, c:Date)");
        assertIsCompatibleWith(target, false, compatible, notCompatible);
        assertMatches(target, false, compatible, notCompatible);
    }

    @Test
    public void testColumnMultiplicitiesInMatching()
    {
        assertMatches("(a:Integer[0..1])", true, Lists.fixedSize.with("(a:Integer[0..1])", "(a:Integer[1])"), Lists.fixedSize.empty());
        assertMatches("(a:Integer[1])", true, Lists.fixedSize.with("(a:Integer[1])"), Lists.fixedSize.with("(a:Integer[0..1])"));
        assertMatches("(a:Integer[0..1])", false, Lists.fixedSize.with("(a:Integer[0..1])"), Lists.fixedSize.with("(a:Integer[1])"));
        assertMatches("(a:Integer[1])", false, Lists.fixedSize.with("(a:Integer[0..1])", "(a:Integer[1])"), Lists.fixedSize.empty());
    }

    @Test
    public void testIsCompatibleWithWildcardColumn()
    {
        assertIsCompatibleWith(
                "(?:Number)",
                true,
                Lists.fixedSize.with("(a:Number)", "(b:Integer)", "(?:Integer)", "(a:Integer, b:String)"),
                Lists.fixedSize.with("(a:Any)", "(b:String)", "(a:String, b:Integer)"));
        assertIsCompatibleWith(
                "(?:Number)",
                false,
                Lists.fixedSize.with("(a:Number)", "(b:Any)", "(?:Any)"),
                Lists.fixedSize.with("(a:Integer)", "(b:String)", "(a:Number, b:String)"));
    }

    @Test
    public void testIsCompatibleWithWildcardColumnBeforeNamedColumn()
    {
        assertIsCompatibleWith(
                "(?:Integer, b:String)",
                true,
                Lists.fixedSize.with("(a:Integer, b:String)", "(c:Integer, b:String)", "(a:Integer, c:Date, b:String)"),
                Lists.fixedSize.with("(a:Integer)", "(a:String)", "(b:String)", "(a:String, b:String)", "(a:Integer, b:Integer)", "(a:Integer, c:String)", "(b:String, a:Integer)"));
        assertIsCompatibleWith(
                "(?:Integer, b:String)",
                false,
                Lists.fixedSize.with("(a:Integer, b:String)", "(a:Number, b:Any)", "(a:Number)"),
                Lists.fixedSize.with("(a:String)", "(b:String)", "(a:String, b:String)", "(a:Integer, b:Integer)", "(a:Integer, c:String)", "(a:Integer, b:String, c:Date)"));
    }

    @Test
    public void testIsCompatibleWithWildcardColumnAfterNamedColumn()
    {
        assertIsCompatibleWith(
                "(b:String, ?:Integer)",
                true,
                Lists.fixedSize.with("(b:String, a:Integer)", "(b:String, c:Integer)", "(b:String, a:Integer, c:Date)"),
                Lists.fixedSize.with("(a:Integer)", "(a:String)", "(b:String)", "(b:String, a:String)", "(b:Integer, a:Integer)", "(c:String, a:Integer)"));
        assertIsCompatibleWith(
                "(b:String, ?:Integer)",
                false,
                Lists.fixedSize.with("(b:String, a:Integer)", "(b:Any, a:Number)", "(b:String)"),
                Lists.fixedSize.with("(a:Integer)", "(b:String, a:String)", "(b:Integer, a:Integer)", "(c:String, a:Integer)", "(b:String, a:Integer, c:Date)"));
    }

    @Test
    public void testIsCompatibleWithWildcardColumnOnlyInValue()
    {
        assertIsCompatibleWith("(a:Integer)", true, Lists.fixedSize.empty(), Lists.fixedSize.with("(?:Integer)"));
        assertIsCompatibleWith("(a:Integer)", false, Lists.fixedSize.empty(), Lists.fixedSize.with("(?:Integer)"));
    }

    @Test
    public void testIsCompatibleWithEmptyRelationType()
    {
        // an empty relation type cannot be written in Pure, but it can result from an operation such as T-Z
        RelationType<?> empty = _RelationType.build(Lists.fixedSize.empty(), null, processorSupport);
        compileRelationTypes("(a:Integer)", "(?:Integer)").forEach(nonEmpty ->
        {
            Assert.assertTrue(_RelationType.isCompatibleWith(nonEmpty, empty, true, processorSupport));
            Assert.assertFalse(_RelationType.isCompatibleWith(nonEmpty, empty, false, processorSupport));
            Assert.assertFalse(_RelationType.isCompatibleWith(empty, nonEmpty, true, processorSupport));
            Assert.assertTrue(_RelationType.isCompatibleWith(empty, nonEmpty, false, processorSupport));
        });
        Assert.assertTrue(_RelationType.isCompatibleWith(empty, empty, true, processorSupport));
        Assert.assertTrue(_RelationType.isCompatibleWith(empty, empty, false, processorSupport));
    }

    @Test
    public void testIsCompatibleWithCoreInstances()
    {
        ListIterable<RelationType<?>> types = compileRelationTypes("(a:Integer)", "(a:Integer, b:String)");
        CoreInstance one = types.get(0);
        CoreInstance two = types.get(1);
        CoreInstance integer = runtime.getCoreInstance(M3Paths.Integer);

        // covariant by default
        Assert.assertTrue(_RelationType.isCompatibleWith(two, one, processorSupport));
        Assert.assertFalse(_RelationType.isCompatibleWith(one, two, processorSupport));

        Assert.assertTrue(_RelationType.isCompatibleWith(two, one, true, processorSupport));
        Assert.assertFalse(_RelationType.isCompatibleWith(one, two, true, processorSupport));
        Assert.assertFalse(_RelationType.isCompatibleWith(two, one, false, processorSupport));
        Assert.assertTrue(_RelationType.isCompatibleWith(one, two, false, processorSupport));

        // types that are not relation types
        Assert.assertFalse(_RelationType.isCompatibleWith(one, integer, processorSupport));
        Assert.assertFalse(_RelationType.isCompatibleWith(integer, one, processorSupport));
        Assert.assertFalse(_RelationType.isCompatibleWith(one, integer, false, processorSupport));
        Assert.assertFalse(_RelationType.isCompatibleWith(integer, one, false, processorSupport));
    }

    @Test
    public void testPropertyWithRelationType()
    {
        assertCompiles(newInstanceWithRelationProperty("(a:Number)", "(a:Integer)"));
        assertCompiles(newInstanceWithRelationProperty("(a:Integer)", "(b:String, a:Integer)"));
        assertCompiles(newInstanceWithRelationProperty("(?:Integer, b:String)", "(a:Integer, b:String)"));

        assertTypeError("Relation<(a:Number)> not a subtype of Relation<(a:Integer)>", newInstanceWithRelationProperty("(a:Integer)", "(a:Number)"));
        assertTypeError("Relation<(a:Integer)> not a subtype of Relation<(a:Integer, b:String)>", newInstanceWithRelationProperty("(a:Integer, b:String)", "(a:Integer)"));
        assertTypeError("Relation<(a:String)> not a subtype of Relation<(?:Integer, b:String)>", newInstanceWithRelationProperty("(?:Integer, b:String)", "(a:String)"));
        assertTypeError("Relation<(a:Integer)> not a subtype of Relation<(b:String, ?:Integer)>", newInstanceWithRelationProperty("(b:String, ?:Integer)", "(a:Integer)"));
    }

    @Test
    public void testPropertyWithFunctionOfRelation()
    {
        // a function that takes a relation can stand in for one that takes a more specific relation
        assertCompiles(newInstanceWithFunctionProperty("(a:Integer)", "(a:Number)"));
        assertCompiles(newInstanceWithFunctionProperty("(a:Integer, b:String)", "(a:Integer)"));

        assertTypeError("LambdaFunction<{Relation<(a:Integer)>[1]->Integer[1]}> not a subtype of Function<{Relation<(a:Number)>[1]->Any[1]}>", newInstanceWithFunctionProperty("(a:Number)", "(a:Integer)"));
        assertTypeError("LambdaFunction<{Relation<(a:Integer, b:String)>[1]->Integer[1]}> not a subtype of Function<{Relation<(a:Integer)>[1]->Any[1]}>", newInstanceWithFunctionProperty("(a:Integer)", "(a:Integer, b:String)"));
    }

    @Test
    public void testArgumentWithFunctionOfRelation()
    {
        assertCompiles(applyToFunctionOfRelation("(a:Integer)", "(a:Number)"));
        assertCompiles(applyToFunctionOfRelation("(a:Integer, b:String)", "(a:Integer)"));
        assertCompiles(applyToFunctionOfRelation("(a:Integer[1])", "(a:Integer[0..1])"));

        assertNoFunctionMatch(applyToFunctionOfRelation("(a:Number)", "(a:Integer)"));
        assertNoFunctionMatch(applyToFunctionOfRelation("(a:Integer)", "(a:Integer, b:String)"));
        assertNoFunctionMatch(applyToFunctionOfRelation("(a:Integer[0..1])", "(a:Integer[1])"));
    }

    @Test
    public void testEqualRelationType()
    {
        String type = "(a:Integer, b:String[1])";
        ListIterable<String> notEqual = Lists.fixedSize.with(
                "(a:Integer, c:String[1])",
                "(a:Integer, b:Integer[1])",
                "(a:Integer, b:String)",
                "(b:String[1], a:Integer)",
                "(a:Integer)",
                "(a:Integer, b:String[1], c:Date)");
        ListIterable<RelationType<?>> types = compileRelationTypes(Lists.mutable.with(type, type).withAll(notEqual));
        RelationType<?> relationType = types.get(0);
        Assert.assertTrue(_RelationType.equalRelationType(relationType, relationType, processorSupport));
        Assert.assertNotSame(relationType, types.get(1));
        Assert.assertTrue(_RelationType.equalRelationType(relationType, types.get(1), processorSupport));
        notEqual.forEachWithIndex((other, i) ->
        {
            Assert.assertFalse(type + " / " + other, _RelationType.equalRelationType(relationType, types.get(i + 2), processorSupport));
            Assert.assertFalse(other + " / " + type, _RelationType.equalRelationType(types.get(i + 2), relationType, processorSupport));
        });
    }

    @Test
    public void testCanConcatenateChecksColumnNames()
    {
        ListIterable<RelationType<?>> types = compileRelationTypes("(a:Integer, b:String)", "(a:Integer, c:String)", "(b:String, a:Integer)", "(a:Integer, ?:String)");
        Assert.assertTrue("same names", canConcatenate(types.get(0), types.get(0)));
        Assert.assertFalse("different names", canConcatenate(types.get(0), types.get(1)));
        Assert.assertFalse("different names", canConcatenate(types.get(1), types.get(0)));
        Assert.assertFalse("different order", canConcatenate(types.get(0), types.get(2)));
        Assert.assertTrue("wildcard", canConcatenate(types.get(0), types.get(3)));
        Assert.assertTrue("wildcard", canConcatenate(types.get(3), types.get(1)));
    }

    @Test
    public void testContainsExtendedPrimitiveType()
    {
        ListIterable<RelationType<?>> types = compileRelationTypes("(a:Integer, b:String)", "(a:Varchar(10), b:String)", "(a:Integer, b:Varchar(10))");
        Assert.assertFalse(_RelationType.containsExtendedPrimitiveType(types.get(0), processorSupport));
        Assert.assertTrue(_RelationType.containsExtendedPrimitiveType(types.get(1), processorSupport));
        Assert.assertTrue(_RelationType.containsExtendedPrimitiveType(types.get(2), processorSupport));
    }

    @Test
    public void testNonExistentColumnTypeInParameter()
    {
        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure",
                "import meta::pure::metamodel::relation::*;\n" +
                        "\n" +
                        "function test::testFn(x:Relation<(c1:test::FakeInt)>[1]):Any[1]\n" +
                        "{\n" +
                        "  $x\n" +
                        "}\n"));
        assertPureException(
                PureCompilationException.class,
                "test::FakeInt has not been defined!", "fromString.pure", 3, 44, 3, 44, 3, 50, e);
    }

    @Test
    public void testNonExistentColumnTypeInReturnType()
    {
        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure",
                "import meta::pure::metamodel::relation::*;\n" +
                        "\n" +
                        "function test::testFn():Relation<(c1:test::FakeInt)>[*]\n" +
                        "{\n" +
                        "  []\n" +
                        "}\n"));
        assertPureException(
                PureCompilationException.class,
                "test::FakeInt has not been defined!", "fromString.pure", 3, 44, 3, 44, 3, 50, e);
    }

    @Test
    public void testNonExistentColumnTypeInCast()
    {
        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure",
                "import meta::pure::metamodel::relation::*;\n" +
                        "\n" +
                        "function test::testFn(x:Any[1]):Any[1]\n" +
                        "{\n" +
                        "  $x->cast(@Relation<(c1:test::FakeInt)>)\n" +
                        "}\n"));
        assertPureException(
                PureCompilationException.class,
                "test::FakeInt has not been defined!", "fromString.pure", 5, 32, 5, 32, 5, 38, e);
    }

    private static void assertIsCompatibleWith(String target, boolean covariant, ListIterable<String> compatible, ListIterable<String> notCompatible)
    {
        assertCompatibility(target, covariant, compatible, notCompatible, (value, targetType) -> _RelationType.isCompatibleWith(value, targetType, covariant, processorSupport));
    }

    private static void assertMatches(String target, boolean covariant, ListIterable<String> matching, ListIterable<String> notMatching)
    {
        assertCompatibility(target, covariant, matching, notMatching, (value, targetType) -> GenericTypeMatch.genericTypeMatches(processorSupport.type_wrapGenericType(targetType), processorSupport.type_wrapGenericType(value), covariant, ParameterMatchBehavior.MATCH_ANYTHING, ParameterMatchBehavior.MATCH_CAUTIOUSLY, processorSupport));
    }

    private static void assertCompatibility(String target, boolean covariant, ListIterable<String> compatible, ListIterable<String> notCompatible, BiPredicate<RelationType<?>, RelationType<?>> test)
    {
        runtime.delete("fromString.pure");
        runtime.compile();
        ListIterable<RelationType<?>> types = compileRelationTypes(Lists.mutable.with(target).withAll(compatible).withAll(notCompatible));
        RelationType<?> targetType = types.get(0);
        compatible.forEachWithIndex((value, i) ->
                Assert.assertTrue(value + " should be compatible with " + target + ", covariant=" + covariant, test.test(types.get(i + 1), targetType)));
        notCompatible.forEachWithIndex((value, i) ->
                Assert.assertFalse(value + " should not be compatible with " + target + ", covariant=" + covariant, test.test(types.get(i + 1 + compatible.size()), targetType)));
    }

    private void assertCompiles(String source)
    {
        compileTestSource("fromString.pure", source);
        clearRuntime();
    }

    private void assertTypeError(String expected, String source)
    {
        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure", source));
        assertPureException(PureCompilationException.class, "Type Error: " + expected, e);
        clearRuntime();
    }

    private void assertNoFunctionMatch(String source)
    {
        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure", source));
        assertPureException(PureCompilationException.class, Pattern.compile("The system can't find a match for the function: test::apply\\(.*", Pattern.DOTALL), e);
        clearRuntime();
    }

    private static boolean canConcatenate(RelationType<?> one, RelationType<?> two)
    {
        return _RelationType.canConcatenate(processorSupport.type_wrapGenericType(one), processorSupport.type_wrapGenericType(two), processorSupport);
    }

    private static ListIterable<RelationType<?>> compileRelationTypes(String... relationTypes)
    {
        return compileRelationTypes(Lists.fixedSize.with(relationTypes));
    }

    private static ListIterable<RelationType<?>> compileRelationTypes(ListIterable<String> relationTypes)
    {
        StringBuilder source = new StringBuilder("Primitive Varchar(x:Integer[1]) extends String\n" +
                "[\n" +
                "  $this->length() <= $x\n" +
                "]\n");
        relationTypes.forEachWithIndex((relationType, i) -> source.append("function func").append(i)
                .append("():meta::pure::metamodel::relation::Relation<").append(relationType).append(">[0..1]\n")
                .append("{\n")
                .append("  [];\n")
                .append("}\n"));
        compileTestSource("fromString.pure", source.toString());
        return relationTypes.collectWithIndex((relationType, i) ->
        {
            FunctionType functionType = (FunctionType) Function.computeFunctionType(runtime.getFunction("func" + i + "__Relation_$0_1$_"), processorSupport);
            return (RelationType<?>) functionType._returnType()._typeArguments().getFirst()._rawType();
        });
    }

    private static String newInstanceWithRelationProperty(String propertyRelationType, String valueRelationType)
    {
        return "Class test::A\n" +
                "{\n" +
                "  rel : meta::pure::metamodel::relation::Relation<" + propertyRelationType + ">[1];\n" +
                "}\n" +
                "function test::testFn(x:meta::pure::metamodel::relation::Relation<" + valueRelationType + ">[1]):test::A[1]\n" +
                "{\n" +
                "  ^test::A(rel = $x)\n" +
                "}\n";
    }

    private static String newInstanceWithFunctionProperty(String propertyRelationType, String valueRelationType)
    {
        return "Class test::A\n" +
                "{\n" +
                "  func : Function<{meta::pure::metamodel::relation::Relation<" + propertyRelationType + ">[1]->Any[1]}>[1];\n" +
                "}\n" +
                "function test::testFn():test::A[1]\n" +
                "{\n" +
                "  ^test::A(func = {x:meta::pure::metamodel::relation::Relation<" + valueRelationType + ">[1] | 1})\n" +
                "}\n";
    }

    private static String applyToFunctionOfRelation(String parameterRelationType, String argumentRelationType)
    {
        return "function test::apply(func:Function<{meta::pure::metamodel::relation::Relation<" + parameterRelationType + ">[1]->Any[1]}>[1]):Any[1]\n" +
                "{\n" +
                "  $func\n" +
                "}\n" +
                "function test::testFn():Any[1]\n" +
                "{\n" +
                "  test::apply({x:meta::pure::metamodel::relation::Relation<" + argumentRelationType + ">[1] | 1})\n" +
                "}\n";
    }
}
