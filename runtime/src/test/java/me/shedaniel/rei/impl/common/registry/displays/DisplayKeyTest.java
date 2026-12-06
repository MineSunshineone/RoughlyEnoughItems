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

package me.shedaniel.rei.impl.common.registry.displays;

import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.display.DisplaySerializer;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.impl.common.category.CategoryIdentifierImpl;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class DisplayKeyTest {
    @Test
    void valueRecordEqualityAndHolderByKey() {
        CategoryIdentifier<Display> cat = new CategoryIdentifierImpl<>(Identifier.fromNamespaceAndPath("minecraft", "crafting"));
        Identifier loc = Identifier.fromNamespaceAndPath("minecraft", "oak_planks");
        DisplayKey k1 = DisplayKey.create(cat, loc);
        DisplayKey k2 = DisplayKey.create(cat, Identifier.fromNamespaceAndPath("minecraft", "oak_planks"));
        assertEquals(k1, k2);
        assertEquals(k1.hashCode(), k2.hashCode());
        assertEquals(cat, k1.categoryIdentifier());
        assertEquals(loc, k1.location());

        DisplaysHolderImpl.ByKey holder = new DisplaysHolderImpl.ByKey();
        Display display = dummyDisplay(cat, loc);
        Display missingDisplay = dummyDisplay(new CategoryIdentifierImpl<>(Identifier.fromNamespaceAndPath("minecraft", "missing")), loc);

        // Removing from a missing category must return false without NPE.
        assertFalse(holder.remove(missingDisplay));

        holder.add(display, "origin");
        assertEquals(1, holder.size());
        assertEquals(Set.of(display), holder.getDisplaysByKey(k2));

        assertTrue(holder.remove(display));
        assertEquals(0, holder.size());
        assertTrue(holder.getDisplaysByKey(k2).isEmpty());
        assertFalse(holder.remove(display));
    }

    private static Display dummyDisplay(CategoryIdentifier<?> category, Identifier location) {
        return new Display() {
            @Override
            public List<EntryIngredient> getInputEntries() {
                return List.of();
            }

            @Override
            public List<EntryIngredient> getOutputEntries() {
                return List.of();
            }

            @Override
            public CategoryIdentifier<?> getCategoryIdentifier() {
                return category;
            }

            @Override
            public Optional<Identifier> getDisplayLocation() {
                return Optional.of(location);
            }

            @Override
            public @Nullable DisplaySerializer<? extends Display> getSerializer() {
                return null;
            }
        };
    }
}
