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

package me.shedaniel.rei.impl.client.registry.display;

import me.shedaniel.rei.api.client.entry.renderer.EntryRenderer;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.display.DisplaySerializer;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntrySerializer;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.comparison.ComparisonContext;
import me.shedaniel.rei.api.common.entry.type.EntryDefinition;
import me.shedaniel.rei.api.common.entry.type.EntryType;
import me.shedaniel.rei.impl.Internals;
import me.shedaniel.rei.impl.client.view.ViewsImpl;
import me.shedaniel.rei.impl.common.InternalLogger;
import me.shedaniel.rei.impl.common.category.CategoryIdentifierImpl;
import me.shedaniel.rei.impl.common.entry.EntryIngredientImpl;
import me.shedaniel.rei.impl.common.entry.TypedEntryStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

public class DisplayCacheAndViewsTest {
    private static final CategoryIdentifier<Display> TEST_CATEGORY =
            new CategoryIdentifierImpl<>(Identifier.fromNamespaceAndPath("test", "category"));

    private static final StringEntryDefinition ITEM_DEF = new StringEntryDefinition(Identifier.fromNamespaceAndPath("test", "item"));
    private static final StringEntryDefinition FLUID_DEF = new StringEntryDefinition(Identifier.fromNamespaceAndPath("test", "fluid"));

    @BeforeAll
    static void initLogger() {
        Internals.attachInstanceSupplier(new InternalLogger() {
            @Override
            public void throwException(Throwable throwable) {
            }

            @Override
            public void log(Level level, String message) {
            }

            @Override
            public void log(Level level, String message, Throwable throwable) {
            }
        }, "logger");
    }

    @Test
    void viewsChecksAllStacksInListInsteadOfEarlyReturningOnFirst() {
        EntryStack<String> nonMatching = stack(ITEM_DEF, "stone");
        EntryStack<String> matchingInput = stack(ITEM_DEF, "oak_log");
        EntryStack<String> matchingOutput = stack(ITEM_DEF, "oak_planks");
        Display display = testDisplay(List.of(matchingInput), List.of(matchingOutput));

        DisplayCacheImpl cache = new DisplayCacheImpl(true, (s, consumer) -> {});
        cache.add(display);
        cache.endReload();

        assertTrue(cache.isCached(display));
        assertTrue(ViewsImpl.isRecipesFor(cache, List.of(nonMatching, matchingOutput), display));
        assertTrue(ViewsImpl.isUsagesFor(cache, List.of(nonMatching, matchingInput), display));
        assertFalse(ViewsImpl.isRecipesFor(cache, List.of(nonMatching), display));
        assertFalse(ViewsImpl.isUsagesFor(cache, List.of(nonMatching), display));
    }

    @Test
    void bridgedStacksMatchInBothDirectionsAndCleanUpOnRemove() {
        EntryStack<String> waterBucket = stack(ITEM_DEF, "water_bucket");
        EntryStack<String> waterFluid = stack(FLUID_DEF, "water");

        // Simulate ITEM("water_bucket") -> FLUID("water") bridge.
        DisplayCacheImpl cache = new DisplayCacheImpl(true, (s, consumer) -> {
            if (s.getType() == ITEM_DEF.getType() && "water_bucket".equals(s.getValue())) {
                consumer.accept(waterFluid);
            }
        });

        Display bucketInputDisplay = testDisplay(List.of(waterBucket), List.of(stack(ITEM_DEF, "mud")));
        Display fluidInputDisplay = testDisplay(List.of(waterFluid), List.of(stack(ITEM_DEF, "obsidian")));
        cache.add(bucketInputDisplay);
        cache.endReload();
        // Also test post-endReload runtime add.
        cache.add(fluidInputDisplay);

        // Querying fluid finds display whose input was water_bucket (indexed via bridge).
        assertTrue(cache.getDisplaysByInput(waterFluid).contains(bucketInputDisplay));
        assertTrue(cache.containsDisplayByInput(waterFluid, bucketInputDisplay));

        // Querying water_bucket finds display whose input was water fluid (queried via bridge).
        assertEquals(Set.of(bucketInputDisplay, fluidInputDisplay), cache.getDisplaysByInput(waterBucket));
        assertTrue(cache.containsDisplayByInput(waterBucket, fluidInputDisplay));

        // Removing bucketInputDisplay cleans up both direct and bridged index entries.
        assertTrue(cache.remove(bucketInputDisplay));
        assertFalse(cache.containsDisplayByInput(waterFluid, bucketInputDisplay));
        assertEquals(Set.of(fluidInputDisplay), cache.getDisplaysByInput(waterBucket));
    }

    @Test
    void disabledCacheSkipsIndexingAndTracksNotCachedDisplays() {
        EntryStack<String> input = stack(ITEM_DEF, "iron_ore");
        EntryStack<String> output = stack(ITEM_DEF, "iron_ingot");
        Display display = testDisplay(List.of(input), List.of(output));

        DisplayCacheImpl cache = new DisplayCacheImpl(false, (s, consumer) -> {});
        cache.add(display);
        cache.endReload();

        assertFalse(cache.doesCache());
        assertFalse(cache.isCached(display));
        assertEquals(1, cache.notCachedSize());
        assertEquals(Set.of(display), cache.getDisplaysNotCached());
        assertTrue(cache.getDisplaysByInput(input).isEmpty());
        assertTrue(cache.remove(display));
        assertEquals(0, cache.notCachedSize());
        assertTrue(cache.getDisplaysNotCached().isEmpty());
    }

    private static EntryStack<String> stack(StringEntryDefinition def, String value) {
        return new TypedEntryStack<>(def, value);
    }

    private static Display testDisplay(List<EntryStack<?>> inputs, List<EntryStack<?>> outputs) {
        List<EntryIngredient> in = inputs.stream().map(EntryIngredientImpl.INSTANCE::of).toList();
        List<EntryIngredient> out = outputs.stream().map(EntryIngredientImpl.INSTANCE::of).toList();
        return new Display() {
            @Override
            public List<EntryIngredient> getInputEntries() {
                return in;
            }

            @Override
            public List<EntryIngredient> getOutputEntries() {
                return out;
            }

            @Override
            public CategoryIdentifier<?> getCategoryIdentifier() {
                return TEST_CATEGORY;
            }

            @Override
            public Optional<Identifier> getDisplayLocation() {
                return Optional.empty();
            }

            @Override
            public @Nullable DisplaySerializer<? extends Display> getSerializer() {
                return null;
            }
        };
    }

    private static final class StringEntryDefinition implements EntryDefinition<String> {
        private final Identifier id;
        private final EntryType<String> type;

        private StringEntryDefinition(Identifier id) {
            this.id = id;
            this.type = new EntryType<>() {
                @Override
                public Identifier getId() {
                    return id;
                }

                @Override
                public EntryDefinition<String> getDefinition() {
                    return StringEntryDefinition.this;
                }
            };
        }

        @Override
        public Class<String> getValueType() {
            return String.class;
        }

        @Override
        public EntryType<String> getType() {
            return type;
        }

        @Override
        public EntryRenderer<String> getRenderer() {
            return null;
        }

        @Override
        public @Nullable Identifier getIdentifier(EntryStack<String> entry, String value) {
            return Identifier.fromNamespaceAndPath(id.getNamespace(), value);
        }

        @Override
        public boolean isEmpty(EntryStack<String> entry, String value) {
            return value == null || value.isEmpty();
        }

        @Override
        public String copy(EntryStack<String> entry, String value) {
            return value;
        }

        @Override
        public String normalize(EntryStack<String> entry, String value) {
            return value;
        }

        @Override
        public String wildcard(EntryStack<String> entry, String value) {
            return value;
        }

        @Override
        public long hash(EntryStack<String> entry, String value, ComparisonContext context) {
            return Objects.hash(id, value);
        }

        @Override
        public boolean equals(String o1, String o2, ComparisonContext context) {
            return Objects.equals(o1, o2);
        }

        @Override
        public @Nullable EntrySerializer<String> getSerializer() {
            return null;
        }

        @Override
        public Component asFormattedText(EntryStack<String> entry, String value) {
            return Component.literal(value);
        }

        @Override
        public Stream<? extends TagKey<?>> getTagsFor(EntryStack<String> entry, String value) {
            return Stream.empty();
        }
    }
}
