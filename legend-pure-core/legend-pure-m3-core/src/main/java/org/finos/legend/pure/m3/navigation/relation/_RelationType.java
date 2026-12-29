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

package org.finos.legend.pure.m3.navigation.relation;

import org.eclipse.collections.api.RichIterable;
import org.eclipse.collections.api.bag.Bag;
import org.eclipse.collections.api.factory.Bags;
import org.eclipse.collections.api.factory.Lists;
import org.eclipse.collections.api.factory.Sets;
import org.eclipse.collections.api.list.ListIterable;
import org.eclipse.collections.api.list.MutableList;
import org.eclipse.collections.api.map.MutableMap;
import org.eclipse.collections.api.set.MutableSet;
import org.eclipse.collections.api.tuple.Pair;
import org.eclipse.collections.impl.tuple.Tuples;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.extension.Stereotype;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.extension.TaggedValue;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.function.Function;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.function.FunctionAccessor;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.relation.Column;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.relation.RelationType;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.relation.RelationTypeCoreInstanceWrapper;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.relationship.Generalization;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.Any;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.Class;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.Type;
import org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.generics.GenericType;
import org.finos.legend.pure.m3.navigation.Instance;
import org.finos.legend.pure.m3.navigation.M3Paths;
import org.finos.legend.pure.m3.navigation.M3Properties;
import org.finos.legend.pure.m3.navigation.PrimitiveUtilities;
import org.finos.legend.pure.m3.navigation.ProcessorSupport;
import org.finos.legend.pure.m3.navigation._package._Package;
import org.finos.legend.pure.m3.navigation.importstub.ImportStub;
import org.finos.legend.pure.m3.navigation.multiplicity.Multiplicity;
import org.finos.legend.pure.m4.coreinstance.AbstractCoreInstanceWrapper;
import org.finos.legend.pure.m4.coreinstance.CoreInstance;
import org.finos.legend.pure.m4.coreinstance.SourceInformation;
import org.finos.legend.pure.m4.exception.PureCompilationException;
import org.finos.legend.pure.m4.serialization.grammar.StringEscape;
import org.finos.legend.pure.m4.tools.SafeAppendable;

public class _RelationType
{
    public static boolean isRelationType(CoreInstance type, ProcessorSupport processorSupport)
    {
        if (type == null)
        {
            return false;
        }
        if (type instanceof RelationType)
        {
            return true;
        }
        return (!(type instanceof Any) || (type instanceof AbstractCoreInstanceWrapper)) && processorSupport.instance_instanceOf(type, M3Paths.RelationType);
    }

    public static String print(CoreInstance relationType, ProcessorSupport processorSupport)
    {
        return print(new StringBuilder(), relationType, processorSupport).toString();
    }

    public static <T extends Appendable> T print(T appendable, CoreInstance relationType, ProcessorSupport processorSupport)
    {
        SafeAppendable safeAppendable = SafeAppendable.wrap(appendable);
        safeAppendable.append('(');
        relationType.getValueForMetaPropertyToMany(M3Properties.columns).forEachWithIndex((c, i) -> _Column.print(((i == 0) ? safeAppendable : safeAppendable.append(", ")), c, processorSupport));
        safeAppendable.append(')');
        return appendable;
    }

    public static Function<?> findColumn(RelationType<?> type, String name, SourceInformation sourceInformation, ProcessorSupport processorSupport)
    {
        String unescapedName = StringEscape.unescape(name);
        Function<?> col = type._columns().detect(c -> unescapedName.equals(c._name()));
        if (col == null)
        {
            throw new PureCompilationException(sourceInformation, "The system can't find the column " + name + " in the Relation " + org.finos.legend.pure.m3.navigation.generictype.GenericType.print(processorSupport.type_wrapGenericType(type), processorSupport));
        }
        return col;
    }

    public static RelationType<?> build(ListIterable<? extends CoreInstance> cols, SourceInformation pureSourceInformation, ProcessorSupport processorSupport)
    {
        RelationType<?> newRelationType = (RelationType<?>) processorSupport.newAnonymousCoreInstance(pureSourceInformation, M3Paths.RelationType);
        bindColumns(newRelationType, cols, pureSourceInformation, processorSupport);
        return newRelationType;
    }

    /**
     * Makes {@code relationType} the owner of {@code cols}: sets them as its columns and points each column's source
     * type, {@code relationType}'s classifier generic type and its generalization to Any back at {@code relationType}.
     * Besides {@link #build}, the M3 instance parser uses this to restore those back-references on a RelationType that
     * was serialized to M4 without them.
     */
    public static void bindColumns(RelationType<?> relationType, ListIterable<? extends CoreInstance> cols, SourceInformation pureSourceInformation, ProcessorSupport processorSupport)
    {
        GenericType source = (GenericType) processorSupport.type_wrapGenericType(relationType);

        cols.forEach(c -> _Column.updateSource((Column<?, ?>) c, source));

        Bag<String> duplicates = cols.collect(c -> ((Column<?, ?>) c)._name(), Bags.mutable.empty()).selectDuplicates();
        if (duplicates.notEmpty())
        {
            throw new PureCompilationException("The relation contains duplicates: " + Sets.mutable.withAll(duplicates));
        }

        // Ensure T is set to parent
        GenericType classifierGenericType = (GenericType) processorSupport.newAnonymousCoreInstance(pureSourceInformation, M3Paths.GenericType);
        classifierGenericType._rawType((Type) _Package.getByUserPath(M3Paths.RelationType, processorSupport));
        classifierGenericType._typeArgumentsAdd(source);
        relationType._classifierGenericType(classifierGenericType);

        // SubType of Any
        Generalization generalization = (Generalization) processorSupport.newAnonymousCoreInstance(pureSourceInformation, M3Paths.Generalization);
        generalization._specific(relationType);
        org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.generics.GenericType anyG = (org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.type.generics.GenericType) processorSupport.newAnonymousCoreInstance(pureSourceInformation, M3Paths.GenericType);
        anyG._rawType((Class<?>) processorSupport.type_TopType());
        generalization._general(anyG);
        relationType._generalizationsAdd(generalization);

        // Set columns
        relationType.setKeyValues(Lists.mutable.with(M3Properties.columns), cols);
    }

    public static Pair<ListIterable<? extends Column<?, ?>>, ListIterable<? extends Column<?, ?>>> alignColumnSets(RichIterable<? extends Column<?, ?>> candidateColumns, RichIterable<? extends Column<?, ?>> signatureColumns, ProcessorSupport processorSupport)
    {
        // Manage wildcards
        MutableList<? extends Pair<? extends Column<?, ?>, ? extends Column<?, ?>>> wildCard = signatureColumns.zip(candidateColumns).select(c -> c.getOne()._nameWildCard(), Lists.mutable.empty());
        MutableList<Column<?, ?>> _candidateColumns = Lists.mutable.withAll(candidateColumns);
        _candidateColumns.removeAll(wildCard.collect(Pair::getTwo));
        MutableList<Column<?, ?>> _signatureColumns = Lists.mutable.withAll(signatureColumns);
        _signatureColumns.removeAll(wildCard.collect(Pair::getOne));

        // Sort both sets and keep the candidate that aligns to the signature.
        MutableList<Column<?, ?>> sortedSignatures = Lists.mutable.withAll(_signatureColumns).sortThisBy(FunctionAccessor::_name);
        MutableSet<String> signatureNames = sortedSignatures.collect(FunctionAccessor::_name, Sets.mutable.empty());
        MutableList<Column<?, ?>> sortedCandidateSub = _candidateColumns.select(c -> signatureNames.contains(c._name())).sortThisBy(FunctionAccessor::_name);

        // Add the wildcards back
        wildCard.forEach(pair ->
        {
            sortedSignatures.add(pair.getOne());
            sortedCandidateSub.add(pair.getTwo());
        });
        return Tuples.pair(sortedCandidateSub, sortedSignatures);
    }

    /**
     * Whether {@code valueType} is compatible with {@code targetType} covariantly. See
     * {@link #isCompatibleWith(RelationType, RelationType, boolean, ProcessorSupport)}.
     */
    public static boolean isCompatibleWith(CoreInstance valueType, CoreInstance targetType, ProcessorSupport processorSupport)
    {
        return isCompatibleWith(valueType, targetType, true, processorSupport);
    }

    /**
     * Whether {@code valueType} and {@code targetType} are both relation types, and {@code valueType} is compatible with
     * {@code targetType}. See {@link #isCompatibleWith(RelationType, RelationType, boolean, ProcessorSupport)}.
     */
    public static boolean isCompatibleWith(CoreInstance valueType, CoreInstance targetType, boolean covariant, ProcessorSupport processorSupport)
    {
        return isRelationType(valueType, processorSupport) &&
                isRelationType(targetType, processorSupport) &&
                isCompatibleWith(RelationTypeCoreInstanceWrapper.toRelationType(valueType), RelationTypeCoreInstanceWrapper.toRelationType(targetType), covariant, processorSupport);
    }

    /**
     * <p>Whether a relation type is compatible with a target relation type. If {@code covariant} is true, this is whether
     * {@code valueType} is a subtype of {@code targetType}, as is needed for a value. If it is false, this is whether
     * {@code valueType} is a supertype of {@code targetType}, as is needed for the parameter of a function.</p>
     *
     * <p>The subtype must have every column of the supertype, with a compatible type, and may have others. The order of
     * the columns does not matter, except that a wildcard column of the target matches only the column in the same
     * position. A wildcard column of {@code valueType} has no special meaning. The multiplicities of the columns are not
     * compared.</p>
     *
     * @param valueType        relation type
     * @param targetType       relation type that valueType should be compatible with
     * @param covariant        whether to test for compatibility covariantly or contravariantly
     * @param processorSupport processor support
     * @return whether valueType is compatible with targetType
     */
    public static boolean isCompatibleWith(RelationType<?> valueType, RelationType<?> targetType, boolean covariant, ProcessorSupport processorSupport)
    {
        MutableList<Column<?, ?>> valueColumns = Lists.mutable.withAll(valueType._columns());
        MutableList<Column<?, ?>> targetColumns = Lists.mutable.withAll(targetType._columns());

        // Match the wildcard columns of the target by position. Going backwards, removing a pair does not move those still to come.
        for (int i = Math.min(valueColumns.size(), targetColumns.size()) - 1; i >= 0; i--)
        {
            if (targetColumns.get(i)._nameWildCard() && !isColumnTypeCompatibleWith(valueColumns.remove(i), targetColumns.remove(i), covariant, processorSupport))
            {
                return false;
            }
        }

        // Match the other columns by name
        MutableList<Column<?, ?>> supertypeColumns = covariant ? targetColumns : valueColumns;
        MutableMap<String, Column<?, ?>> subtypeColumnsByName = (covariant ? valueColumns : targetColumns).toMap(FunctionAccessor::_name, c -> c);
        return supertypeColumns.allSatisfy(supertypeColumn ->
        {
            Column<?, ?> subtypeColumn = subtypeColumnsByName.get(supertypeColumn._name());
            return (subtypeColumn != null) &&
                    isColumnTypeCompatibleWith(covariant ? subtypeColumn : supertypeColumn, covariant ? supertypeColumn : subtypeColumn, covariant, processorSupport);
        });
    }

    private static boolean isColumnTypeCompatibleWith(Column<?, ?> valueColumn, Column<?, ?> targetColumn, boolean covariant, ProcessorSupport processorSupport)
    {
        return org.finos.legend.pure.m3.navigation.generictype.GenericType.isGenericCompatibleWith(_Column.getColumnType(valueColumn), _Column.getColumnType(targetColumn), covariant, processorSupport);
    }

    public static boolean equalRelationType(CoreInstance one, CoreInstance two, ProcessorSupport processorSupport)
    {
        if (!isRelationType(two, processorSupport))
        {
            return false;
        }
        ListIterable<? extends CoreInstance> col_one = one.getValueForMetaPropertyToMany(M3Properties.columns);
        ListIterable<? extends CoreInstance> col_two = two.getValueForMetaPropertyToMany(M3Properties.columns);
        int size = col_one.size();
        if (size != col_two.size())
        {
            return false;
        }

        for (int i = 0; i < size; i++)
        {
            CoreInstance c1 = col_one.get(i);
            CoreInstance c2 = col_two.get(i);

            if (!PrimitiveUtilities.getStringValue(c1.getValueForMetaPropertyToOne(M3Properties.name)).equals(PrimitiveUtilities.getStringValue(c2.getValueForMetaPropertyToOne(M3Properties.name))))
            {
                return false;
            }

            CoreInstance classifierGenericType1 = c1.getValueForMetaPropertyToOne(M3Properties.classifierGenericType);
            CoreInstance classifierGenericType2 = c2.getValueForMetaPropertyToOne(M3Properties.classifierGenericType);

            CoreInstance typeOne = Instance.getValueForMetaPropertyToOneResolved(classifierGenericType1.getValueForMetaPropertyToMany(M3Properties.typeArguments).get(1), M3Properties.rawType, processorSupport);
            CoreInstance typeTwo = Instance.getValueForMetaPropertyToOneResolved(classifierGenericType2.getValueForMetaPropertyToMany(M3Properties.typeArguments).get(1), M3Properties.rawType, processorSupport);
            if (typeOne != typeTwo)
            {
                return false;
            }

            CoreInstance multiplicityOne = classifierGenericType1.getValueForMetaPropertyToMany(M3Properties.multiplicityArguments).get(0);
            CoreInstance multiplicityTwo = classifierGenericType2.getValueForMetaPropertyToMany(M3Properties.multiplicityArguments).get(0);
            if (!Multiplicity.multiplicitiesEqual(multiplicityOne, multiplicityTwo))
            {
                return false;
            }
        }
        return true;
    }

    public static boolean canConcatenate(CoreInstance one, CoreInstance two, ProcessorSupport processorSupport)
    {
        MutableList<Column<?, ?>> columns1 = Lists.mutable.withAll(((RelationType<?>) one.getValueForMetaPropertyToOne(M3Properties.rawType))._columns());
        MutableList<Column<?, ?>> columns2 = Lists.mutable.withAll(((RelationType<?>) two.getValueForMetaPropertyToOne(M3Properties.rawType))._columns());
        return columns1.zip(columns2).allSatisfy(b -> (b.getOne()._nameWildCard() || b.getTwo()._nameWildCard() || b.getOne()._name().equals(b.getTwo()._name())) &&
                (org.finos.legend.pure.m3.navigation.generictype.GenericType.isGenericCompatibleWith(_Column.getColumnType(b.getOne()), _Column.getColumnType(b.getTwo()), processorSupport)
                        || org.finos.legend.pure.m3.navigation.generictype.GenericType.isGenericCompatibleWith(_Column.getColumnType(b.getTwo()), _Column.getColumnType(b.getOne()), processorSupport)
                        || hasMeaningfulCommonType(_Column.getColumnType(b.getOne()), _Column.getColumnType(b.getTwo()), processorSupport)));
    }

    // Columns whose types are not on the same subtype chain (e.g. Integer/Double, Varchar(10)/Varchar(50))
    // can still be set-operated when a non-Any common supertype exists; merge() infers it via the same call.
    private static boolean hasMeaningfulCommonType(GenericType a, GenericType b, ProcessorSupport processorSupport)
    {
        CoreInstance common = org.finos.legend.pure.m3.navigation.generictype.GenericType.findBestCommonGenericType(Lists.mutable.with(a, b), true, false, processorSupport);
        CoreInstance commonRawType = Instance.getValueForMetaPropertyToOneResolved(common, M3Properties.rawType, processorSupport);
        return commonRawType != null && !org.finos.legend.pure.m3.navigation.type.Type.isTopType(commonRawType, processorSupport);
    }

    public static GenericType merge(GenericType existingGenericType, GenericType genericTypeCopy, boolean isCovariant, ProcessorSupport processorSupport)
    {
        MutableList<Column<?, ?>> columns1 = Lists.mutable.withAll(((RelationType<?>) existingGenericType.getValueForMetaPropertyToOne(M3Properties.rawType))._columns());
        MutableList<Column<?, ?>> columns2 = Lists.mutable.withAll(((RelationType<?>) genericTypeCopy.getValueForMetaPropertyToOne(M3Properties.rawType))._columns());

        GenericType res = (GenericType) processorSupport.newGenericType(null, existingGenericType, true);
        res._rawType(
                _RelationType.build(
                        columns1.zip(columns2).collect(c ->
                        {
                            boolean wildcard = c.getOne()._nameWildCard() && c.getTwo()._nameWildCard();
                            if (!c.getOne()._nameWildCard() && !c.getTwo()._nameWildCard())
                            {
                                if (!c.getOne()._name().equals(c.getTwo()._name()))
                                {
                                    throw new PureCompilationException("Incompatible types " + _RelationType.print(existingGenericType.getValueForMetaPropertyToOne(M3Properties.rawType), processorSupport) + " && " +
                                            _RelationType.print(genericTypeCopy.getValueForMetaPropertyToOne(M3Properties.rawType), processorSupport));
                                }
                            }
                            String cName = c.getOne()._nameWildCard() ? c.getTwo()._name() : c.getOne()._name();
                            GenericType a = _Column.getColumnType(c.getOne());
                            GenericType b = _Column.getColumnType(c.getTwo());
                            Type rawTypeA = (Type) Instance.getValueForMetaPropertyToOneResolved(a, M3Properties.rawType, processorSupport);
                            Type rawTypeB = (Type) Instance.getValueForMetaPropertyToOneResolved(b, M3Properties.rawType, processorSupport);
                            GenericType merged = rawTypeA == null ? b : rawTypeB == null ? a : (GenericType) org.finos.legend.pure.m3.navigation.generictype.GenericType.findBestCommonGenericType(Lists.mutable.with(a, b), isCovariant, false, genericTypeCopy.getSourceInformation(), processorSupport);
                            org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.multiplicity.Multiplicity mergedMul = rawTypeA == null ? _Column.getColumnMultiplicity(c.getTwo()) : rawTypeB == null ? _Column.getColumnMultiplicity(c.getOne()) : (org.finos.legend.pure.m3.coreinstance.meta.pure.metamodel.multiplicity.Multiplicity) Multiplicity.minSubsumingMultiplicity(_Column.getColumnMultiplicity(c.getOne()), _Column.getColumnMultiplicity(c.getTwo()), processorSupport);
                            RichIterable<? extends Stereotype> stereotypesA = c.getOne()._stereotypes() == null ? Lists.mutable.empty() : c.getOne()._stereotypes();
                            RichIterable<? extends Stereotype> stereotypesB = c.getTwo()._stereotypes() == null ? Lists.mutable.empty() : c.getTwo()._stereotypes();
                            RichIterable<? extends Stereotype> mergedStereotypes = Lists.mutable.<Stereotype>withAll(stereotypesA).withAll(stereotypesB).distinct();
                            RichIterable<? extends TaggedValue> taggedValuesA = c.getOne()._taggedValues() == null ? Lists.mutable.empty() : c.getOne()._taggedValues();
                            RichIterable<? extends TaggedValue> taggedValuesB = c.getTwo()._taggedValues() == null ? Lists.mutable.empty() : c.getTwo()._taggedValues();
                            RichIterable<? extends TaggedValue> mergedTaggedValues = Lists.mutable.<TaggedValue>withAll(taggedValuesA).withAll(taggedValuesB).distinctBy(TaggedValue::_tag);
                            return _Column.getColumnInstance(cName, wildcard, merged, mergedMul, mergedStereotypes, mergedTaggedValues, null, processorSupport);
                        }),
                        existingGenericType.getValueForMetaPropertyToOne(M3Properties.rawType).getSourceInformation(),
                        processorSupport
                )
        );
        return res;
    }

    public static boolean containsExtendedPrimitiveType(CoreInstance relationType, ProcessorSupport processorSupport)
    {
        return ((RelationType<?>) relationType)._columns()
                .anySatisfy(b -> org.finos.legend.pure.m3.navigation.generictype.GenericType.testContainsExtendedPrimitiveTypes(_Column.getColumnType(b), processorSupport));
    }

    public static boolean isRelationTypeFullyConcrete(CoreInstance relationType, boolean checkFunctionTypes, ProcessorSupport processorSupport)
    {
        return ((RelationType<?>) relationType)._columns()
                .allSatisfy(c -> org.finos.legend.pure.m3.navigation.generictype.GenericType.isGenericTypeFullyConcrete(_Column.getColumnType(c), checkFunctionTypes, processorSupport));
    }

    public static boolean isRelationTypeFullyDefined(CoreInstance relationType, ProcessorSupport processorSupport)
    {
        return ((RelationType<?>) relationType)._columns()
                .allSatisfy(c -> org.finos.legend.pure.m3.navigation.generictype.GenericType.isGenericTypeFullyDefined(_Column.getColumnType(c), processorSupport));
    }

    public static void resolveImportStubs(CoreInstance relationType, ProcessorSupport processorSupport)
    {
        relationType.getValueForMetaPropertyToMany(M3Properties.columns).forEach(c ->
        {
            c.getValueForMetaPropertyToMany(M3Properties.stereotypes).forEach(s -> ImportStub.withImportStubByPass(s, processorSupport));
            c.getValueForMetaPropertyToMany(M3Properties.taggedValues).forEach(tv -> ImportStub.withImportStubByPass(tv.getValueForMetaPropertyToOne(M3Properties.tag), processorSupport));
            CoreInstance classifierGenericType = c.getValueForMetaPropertyToOne(M3Properties.classifierGenericType);
            classifierGenericType.getValueForMetaPropertyToMany(M3Properties.multiplicityArguments).forEach(arg -> ImportStub.withImportStubByPass(arg, processorSupport));
            // the first type argument of the column type is the relation type itself: we skip it to avoid infinite recursion
            CoreInstance type = classifierGenericType.getValueForMetaPropertyToMany(M3Properties.typeArguments).get(1);
            org.finos.legend.pure.m3.navigation.generictype.GenericType.resolveImportStubs(type, processorSupport);
        });
    }
}
