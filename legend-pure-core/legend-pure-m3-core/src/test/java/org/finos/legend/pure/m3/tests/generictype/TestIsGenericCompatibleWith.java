// Copyright 2020 Goldman Sachs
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

package org.finos.legend.pure.m3.tests.generictype;

import org.eclipse.collections.api.map.MapIterable;
import org.finos.legend.pure.m3.navigation.Instance;
import org.finos.legend.pure.m3.navigation.M3Paths;
import org.finos.legend.pure.m3.navigation.M3Properties;
import org.finos.legend.pure.m3.navigation.generictype.GenericType;
import org.finos.legend.pure.m3.tests.AbstractPureTestWithCoreCompiledPlatform;
import org.finos.legend.pure.m4.coreinstance.CoreInstance;
import org.finos.legend.pure.m4.exception.PureCompilationException;
import org.junit.After;
import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.regex.Pattern;

// WRITE IN MODELING A TEST WITH AN INSTANCE USING A PROPERTY NOT DEFINED IN THE CLASS
// "function func(emp:Employee[1]):HomeAddress[1]\n" + was compiling where it should be "function func(emp:Employee<Address>[1]):HomeAddress[1]\n"

public class TestIsGenericCompatibleWith extends AbstractPureTestWithCoreCompiledPlatform
{
    @BeforeClass
    public static void setUp()
    {
        setUpRuntime(getExtra());
    }

    @After
    public void clearRuntime()
    {
        runtime.delete("fromString.pure");
        try
        {
            runtime.compile();
        }
        catch (PureCompilationException ignore)
        {
            setUp();
        }
    }

    @Test
    public void testIsGenericCompatibleWith_TypeParamInClass()
    {
        compileTestSource("fromString.pure", "Class Employee<T>\n" +
                "{\n" +
                "   address : T[1];\n" +
                "}\n" +
                "Class Address\n" +
                "{\n" +
                "}\n" +
                "Class HomeAddress extends Address\n" +
                "{\n" +
                "}\n" +
                "Class VacationAddress extends Address\n" +
                "{\n" +
                "}\n" +
                "^Employee<Address> i1 (address = ^VacationAddress())\n" +
                "^Employee<HomeAddress> i2 (address = ^HomeAddress())\n");
        CoreInstance i1 = Instance.extractGenericTypeFromInstance(processorSupport.package_getByUserPath("i1"), processorSupport);
        CoreInstance i2 = Instance.extractGenericTypeFromInstance(processorSupport.package_getByUserPath("i2"), processorSupport);
        Assert.assertFalse(GenericType.isGenericCompatibleWith(i1, i2, processorSupport));
        Assert.assertTrue(GenericType.isGenericCompatibleWith(i2, i1, processorSupport));
    }

    @Test
    public void testIsGenericCompatibleWith_TypeParamInType()
    {
        compileTestSource("fromString.pure", "Class Person" +
                "{" +
                "}" +
                "Class Employee<Z> extends Person\n" +
                "{\n" +
                "   address : Z[1];\n" +
                "}\n" +
                "Class Address\n" +
                "{\n" +
                "}\n" +
                "Class HomeAddress extends Address\n" +
                "{\n" +
                "}\n" +
                "Class VacationAddress extends Address\n" +
                "{\n" +
                "}\n" +
                "^Employee<Address> i3 (address = ^VacationAddress())\n" +
                "function func(emp:Employee<Address>[1]):HomeAddress[1]\n" +
                "{\n" +
                "   ^HomeAddress();\n" +
                "}\n" +
                "function func2(emp:Person[1]):HomeAddress[1]\n" +
                "{\n" +
                "   ^HomeAddress();\n" +
                "}\n");

        CoreInstance unresolvedPropertyGenericType = Instance.extractGenericTypeFromInstance(Instance.getValueForMetaPropertyToManyResolved(processorSupport.package_getByUserPath("Employee"), M3Properties.properties, processorSupport).getFirst(), processorSupport);
        CoreInstance resolvedPropertyGenericType = GenericType.reprocessTypeParametersUsingGenericTypeOwnerContext(Instance.extractGenericTypeFromInstance(processorSupport.package_getByUserPath("i1"), processorSupport), unresolvedPropertyGenericType, processorSupport);

        CoreInstance functionGenericType = Instance.extractGenericTypeFromInstance(processorSupport.package_getByUserPath("func_Employee_1__HomeAddress_1_"), processorSupport);

        CoreInstance function2GenericType = Instance.extractGenericTypeFromInstance(processorSupport.package_getByUserPath("func2_Person_1__HomeAddress_1_"), processorSupport);

        Assert.assertFalse(GenericType.isGenericCompatibleWith(resolvedPropertyGenericType, functionGenericType, processorSupport));
        // The following one is false because FunctionDefinition is not a subtype of a Property
        Assert.assertFalse(GenericType.isGenericCompatibleWith(functionGenericType, resolvedPropertyGenericType, processorSupport));
        Assert.assertFalse(GenericType.genericTypesEqual(functionGenericType, function2GenericType, processorSupport));
        Assert.assertTrue(GenericType.isGenericCompatibleWith(function2GenericType, functionGenericType, processorSupport));
        Assert.assertFalse(GenericType.isGenericCompatibleWith(functionGenericType, function2GenericType, processorSupport));
    }

    @Test
    public void testGenericFunctionTypeCompatibleWithItself()
    {
        compileTestSource("fromString.pure", "Class TestClass { fn : Function<{Integer[1]->Function<{Float[1]->Boolean[1]}>[1]}>[1]; }");
        CoreInstance prop = processorSupport.class_findPropertyUsingGeneralization(runtime.getCoreInstance("TestClass"), "fn");
        CoreInstance genericType = Instance.getValueForMetaPropertyToOneResolved(processorSupport.function_getFunctionType(prop), M3Properties.returnType, processorSupport);

        // Test that we got the right generic type
        Assert.assertTrue(Instance.instanceOf(genericType, M3Paths.GenericType, processorSupport));
        Assert.assertEquals("Function<{Integer[1]->Function<{Float[1]->Boolean[1]}>[1]}>", GenericType.print(genericType, processorSupport));

        // Test that it is compatible with itself
        Assert.assertTrue(GenericType.genericTypesEqual(genericType, genericType, processorSupport));
        Assert.assertTrue(GenericType.isGenericCompatibleWith(genericType, genericType, processorSupport));

        // Test that it is compatible with a copy of itself
        CoreInstance copy = GenericType.copyGenericType(genericType, processorSupport);
        Assert.assertTrue(GenericType.genericTypesEqual(genericType, copy, processorSupport));
        Assert.assertTrue(GenericType.isGenericCompatibleWith(genericType, copy, processorSupport));
    }

    @Test
    public void testFunctionsOfFunctions()
    {
        String takesInteger = "Function<{Integer[1]->Any[1]}>";
        String takesNumber = "Function<{Number[1]->Any[1]}>";
        assertFunctionSubtype(takesNumber, takesInteger);
        assertFunctionSubtype(functionOf(takesInteger), functionOf(takesNumber));
        assertFunctionSubtype(functionOf(functionOf(takesNumber)), functionOf(functionOf(takesInteger)));

        String returnsInteger = "Function<{String[1]->Integer[1]}>";
        String returnsNumber = "Function<{String[1]->Number[1]}>";
        assertFunctionSubtype(returnsInteger, returnsNumber);
        assertFunctionSubtype(functionOf(returnsNumber), functionOf(returnsInteger));
        assertFunctionSubtype(functionOf(functionOf(returnsInteger)), functionOf(functionOf(returnsNumber)));
    }

    @Test
    public void testFunctionsOfFunctionSubclasses()
    {
        String function = "Function<{String[1]->Number[1]}>";
        String lambda = "LambdaFunction<{String[1]->Number[1]}>";
        assertFunctionSubtype(lambda, function);
        assertFunctionSubtype(functionOf(function), functionOf(lambda));

        // Both the class and the function type are more specific
        String integerLambda = "LambdaFunction<{String[1]->Integer[1]}>";
        assertFunctionSubtype(integerLambda, function);
        assertFunctionSubtype(functionOf(function), functionOf(integerLambda));
    }

    @Test
    public void testFunctionsOfAnyFunction()
    {
        assertFunctionSubtype("Function<{String[1]->Number[1]}>", "Function<Any>");
        assertFunctionSubtype(functionOf("Function<Any>"), functionOf("Function<{String[1]->Number[1]}>"));
    }

    @Test
    public void testPropertyWithFunctionOfFunction()
    {
        String source = "Class TestClass\n" +
                "{\n" +
                "  fn : Function<{Function<{String[1]->%s[1]}>[1]->Any[1]}>[1];\n" +
                "}\n" +
                "function test():TestClass[1]\n" +
                "{\n" +
                "  ^TestClass(fn = {f:Function<{String[1]->%s[1]}>[1] | 1})\n" +
                "}\n";
        compileTestSource("fromString.pure", String.format(source, "Integer", "Number"));
        clearRuntime();

        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure", String.format(source, "Number", "Integer")));
        assertPureException(PureCompilationException.class, "Type Error: LambdaFunction<{Function<{String[1]->Integer[1]}>[1]->Integer[1]}> not a subtype of Function<{Function<{String[1]->Number[1]}>[1]->Any[1]}>", e);
    }

    @Test
    public void testArgumentWithFunctionOfFunction()
    {
        String source = "function apply(fn:Function<{Function<{String[1]->%s[1]}>[1]->Any[1]}>[1]):Any[1]\n" +
                "{\n" +
                "  $fn\n" +
                "}\n" +
                "function test():Any[1]\n" +
                "{\n" +
                "  apply({f:Function<{String[1]->%s[1]}>[1] | 1})\n" +
                "}\n";
        compileTestSource("fromString.pure", String.format(source, "Integer", "Number"));
        clearRuntime();

        PureCompilationException e = Assert.assertThrows(PureCompilationException.class, () -> compileTestSource("fromString.pure", String.format(source, "Number", "Integer")));
        assertPureException(PureCompilationException.class, Pattern.compile("The system can't find a match for the function: apply\\(.*", Pattern.DOTALL), e);
    }

    private static String functionOf(String type)
    {
        return "Function<{" + type + "[1]->Any[1]}>";
    }

    private void assertFunctionSubtype(String subtype, String supertype)
    {
        compileTestSource("fromString.pure", "Class TestClass\n" +
                "{\n" +
                "  subtype : " + subtype + "[1];\n" +
                "  supertype : " + supertype + "[1];\n" +
                "}\n");
        MapIterable<String, CoreInstance> props = processorSupport.class_getSimplePropertiesByName(runtime.getCoreInstance("TestClass"));
        CoreInstance sub = Instance.getValueForMetaPropertyToOneResolved(processorSupport.function_getFunctionType(props.get("subtype")), M3Properties.returnType, processorSupport);
        CoreInstance sup = Instance.getValueForMetaPropertyToOneResolved(processorSupport.function_getFunctionType(props.get("supertype")), M3Properties.returnType, processorSupport);

        String message = subtype + " / " + supertype;
        Assert.assertTrue(message, GenericType.isGenericCompatibleWith(sub, sup, true, processorSupport));
        Assert.assertFalse(message, GenericType.isGenericCompatibleWith(sup, sub, true, processorSupport));
        Assert.assertTrue(message, GenericType.isGenericCompatibleWith(sup, sub, false, processorSupport));
        Assert.assertFalse(message, GenericType.isGenericCompatibleWith(sub, sup, false, processorSupport));
        clearRuntime();
    }

    @Test
    public void testGenericLambdaFunctionTypeCompatibleWithGenericFunctionType()
    {
        compileTestSource("fromString.pure", "Class TestClass\n" +
                "{\n" +
                "  fn : Function<{Integer[1]->Function<{Float[1]->Boolean[1]}>[1]}>[1];\n" +
                "  lfn : LambdaFunction<{Integer[1]->LambdaFunction<{Float[1]->Boolean[1]}>[1]}>[1];\n" +
                "}\n");
        MapIterable<String, CoreInstance> props = processorSupport.class_getSimplePropertiesByName(runtime.getCoreInstance("TestClass"));
        CoreInstance fnProp = props.get("fn");
        CoreInstance lfnProp = props.get("lfn");

        CoreInstance fnGenericType = Instance.getValueForMetaPropertyToOneResolved(processorSupport.function_getFunctionType(fnProp), M3Properties.returnType, processorSupport);
        Assert.assertEquals("Function<{Integer[1]->Function<{Float[1]->Boolean[1]}>[1]}>", GenericType.print(fnGenericType, processorSupport));
        Assert.assertTrue(GenericType.isGenericCompatibleWith(fnGenericType, fnGenericType, processorSupport));
        Assert.assertTrue(GenericType.isGenericCompatibleWith(fnGenericType, GenericType.copyGenericType(fnGenericType, processorSupport), processorSupport));

        CoreInstance lfnGenericType = Instance.getValueForMetaPropertyToOneResolved(processorSupport.function_getFunctionType(lfnProp), M3Properties.returnType, processorSupport);
        Assert.assertEquals("LambdaFunction<{Integer[1]->LambdaFunction<{Float[1]->Boolean[1]}>[1]}>", GenericType.print(lfnGenericType, processorSupport));
        Assert.assertTrue(GenericType.isGenericCompatibleWith(lfnGenericType, GenericType.copyGenericType(lfnGenericType, processorSupport), processorSupport));

        Assert.assertTrue(GenericType.isGenericCompatibleWith(lfnGenericType, fnGenericType, processorSupport));
    }

    // Make sure we can model a Set of Function having any time of parameters (the type check should work)

}
