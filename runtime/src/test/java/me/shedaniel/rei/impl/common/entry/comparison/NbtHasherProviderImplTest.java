/*
 * This file is licensed under the MIT License, part of Roughly Enough Items.
 * Copyright (c) 2018, 2019, 2020, 2021, 2022, 2023 shedaniel
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package me.shedaniel.rei.impl.common.entry.comparison;

import com.mojang.serialization.Codec;
import me.shedaniel.rei.api.common.entry.comparison.ComparisonContext;
import me.shedaniel.rei.api.common.entry.comparison.EntryComparator;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class NbtHasherProviderImplTest {
    private static final DataComponentType<String> TYPE_A = DataComponentType.<String>builder().persistent(Codec.STRING).build();
    private static final DataComponentType<Integer> TYPE_B = DataComponentType.<Integer>builder().persistent(Codec.INT).build();
    private static final DataComponentType<String> TYPE_C = DataComponentType.<String>builder().persistent(Codec.STRING).build();

    @Test
    void defaultHasherHandlesNonPatchedDataComponentMapWithoutNpe() {
        EntryComparator<DataComponentMap> hasher = NbtHasherProviderImpl.INSTANCE.provide();
        DataComponentMap simpleMap = DataComponentMap.builder()
                .set(TYPE_A, "alpha")
                .set(TYPE_B, 42)
                .build();

        long hash = assertDoesNotThrow(() -> hasher.hash(ComparisonContext.EXACT, simpleMap));
        assertEquals(hash, hasher.hash(ComparisonContext.EXACT, simpleMap));
        assertEquals(0L, hasher.hash(ComparisonContext.EXACT, null));
    }

    @Test
    void hasherIsOrderIndependentAcrossIterationOrders() {
        DataComponentMap orderAB = orderedMap(TYPE_A, "alpha", TYPE_B, 42);
        DataComponentMap orderBA = orderedMap(TYPE_B, 42, TYPE_A, "alpha");

        EntryComparator<DataComponentMap> defaultHasher = NbtHasherProviderImpl.INSTANCE.provide();
        assertEquals(
                defaultHasher.hash(ComparisonContext.EXACT, orderAB),
                defaultHasher.hash(ComparisonContext.EXACT, orderBA)
        );

        EntryComparator<DataComponentMap> ignoringC = NbtHasherProviderImpl.INSTANCE.provide(TYPE_C);
        assertEquals(
                ignoringC.hash(ComparisonContext.EXACT, orderAB),
                ignoringC.hash(ComparisonContext.EXACT, orderBA)
        );
    }

    @Test
    void ignoredKeysAreExcludedFromHash() {
        DataComponentMap withC1 = DataComponentMap.builder()
                .set(TYPE_A, "alpha")
                .set(TYPE_C, "one")
                .build();
        DataComponentMap withC2 = DataComponentMap.builder()
                .set(TYPE_A, "alpha")
                .set(TYPE_C, "two")
                .build();
        DataComponentMap differentA = DataComponentMap.builder()
                .set(TYPE_A, "beta")
                .set(TYPE_C, "one")
                .build();

        EntryComparator<DataComponentMap> ignoringC = NbtHasherProviderImpl.INSTANCE.provide(TYPE_C);
        assertEquals(
                ignoringC.hash(ComparisonContext.EXACT, withC1),
                ignoringC.hash(ComparisonContext.EXACT, withC2)
        );
        assertNotEquals(
                ignoringC.hash(ComparisonContext.EXACT, withC1),
                ignoringC.hash(ComparisonContext.EXACT, differentA)
        );
    }

    private static DataComponentMap orderedMap(DataComponentType<?> k1, Object v1, DataComponentType<?> k2, Object v2) {
        Map<DataComponentType<?>, Object> map = new LinkedHashMap<>();
        map.put(k1, v1);
        map.put(k2, v2);
        return new DataComponentMap() {
            @SuppressWarnings("unchecked")
            @Override
            public <T> @Nullable T get(DataComponentType<? extends T> type) {
                return (T) map.get(type);
            }

            @Override
            public Set<DataComponentType<?>> keySet() {
                return map.keySet();
            }

            @SuppressWarnings({"rawtypes", "unchecked"})
            @Override
            public Iterator<TypedDataComponent<?>> iterator() {
                Iterator<Map.Entry<DataComponentType<?>, Object>> it = map.entrySet().iterator();
                return new Iterator<>() {
                    @Override
                    public boolean hasNext() {
                        return it.hasNext();
                    }

                    @Override
                    public TypedDataComponent<?> next() {
                        Map.Entry<DataComponentType<?>, Object> e = it.next();
                        return new TypedDataComponent((DataComponentType) e.getKey(), e.getValue());
                    }
                };
            }
        };
    }
}
