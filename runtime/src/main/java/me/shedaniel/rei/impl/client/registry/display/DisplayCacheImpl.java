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

import com.google.common.base.Stopwatch;
import com.google.common.collect.Multimaps;
import com.google.common.collect.SetMultimap;
import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.type.EntryTypeRegistry;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.impl.common.InternalLogger;
import me.shedaniel.rei.impl.common.entry.type.EntryTypeRegistryImpl;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class DisplayCacheImpl implements DisplayCache {
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final boolean cache;
    private final BiConsumer<EntryStack<?>, Consumer<EntryStack<?>>> bridgeExpander;
    private Set<Display> displaysCached = new ReferenceOpenHashSet<>();
    private Set<Display> displaysNotCached = new ReferenceOpenHashSet<>();
    @Nullable
    private volatile Set<Display> displaysNotCachedSnapshot = Set.of();
    @Nullable
    private SetMultimap<EntryStack<?>, Display> displaysByInput;
    @Nullable
    private SetMultimap<EntryStack<?>, Display> displaysByOutput;
    private boolean preprocessed = false;
    
    public DisplayCacheImpl(boolean init) {
        this(init && ConfigObject.getInstance().doesCacheDisplayLookup(), DisplayCacheImpl::defaultExpandBridges);
    }
    
    DisplayCacheImpl(boolean cache, BiConsumer<EntryStack<?>, Consumer<EntryStack<?>>> bridgeExpander) {
        this.cache = cache;
        this.bridgeExpander = bridgeExpander;
        this.displaysByInput = this.cache ? createSetMultimap() : null;
        this.displaysByOutput = this.cache ? createSetMultimap() : null;
    }
    
    private static void defaultExpandBridges(EntryStack<?> stack, Consumer<EntryStack<?>> consumer) {
        if (stack == null || stack.isEmpty()) return;
        try {
            EntryTypeRegistry registry = EntryTypeRegistry.getInstance();
            if (registry instanceof EntryTypeRegistryImpl impl) {
                impl.forEachBridged(stack, bridged -> {
                    if (bridged != null && !bridged.isEmpty()) {
                        consumer.accept(bridged);
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }
    
    @Override
    public int cachedSize() {
        lock.readLock().lock();
        try {
            return this.displaysCached.size();
        } finally {
            lock.readLock().unlock();
        }
    }
    
    @Override
    public int notCachedSize() {
        lock.readLock().lock();
        try {
            return this.displaysNotCached.size();
        } finally {
            lock.readLock().unlock();
        }
    }
    
    @Override
    public boolean doesCache() {
        return this.cache;
    }
    
    @Override
    public boolean isCached(Display display) {
        if (!this.cache) return false;
        lock.readLock().lock();
        try {
            return this.displaysCached.contains(display);
        } finally {
            lock.readLock().unlock();
        }
    }
    
    @Override
    public void add(Display display) {
        lock.writeLock().lock();
        try {
            if (this.cache) {
                if (!this.preprocessed) {
                    this.displaysNotCached.add(display);
                    this.displaysNotCachedSnapshot = null;
                } else {
                    this.process(display);
                    this.displaysCached.add(display);
                }
            } else {
                this.displaysNotCached.add(display);
                this.displaysNotCachedSnapshot = null;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }
    
    @Override
    public boolean remove(Display display) {
        lock.writeLock().lock();
        try {
            if (this.cache) {
                if (!this.preprocessed) {
                    boolean removed = this.displaysNotCached.remove(display);
                    if (removed) {
                        this.displaysNotCachedSnapshot = null;
                    }
                    return removed;
                } else {
                    boolean removed = this.displaysCached.remove(display);
                    if (removed) {
                        for (EntryIngredient input : display.getInputEntries()) {
                            for (EntryStack<?> stack : input) {
                                this.displaysByInput.remove(stack, display);
                                this.bridgeExpander.accept(stack, bridged -> this.displaysByInput.remove(bridged, display));
                            }
                        }
                        for (EntryIngredient output : display.getOutputEntries()) {
                            for (EntryStack<?> stack : output) {
                                this.displaysByOutput.remove(stack, display);
                                this.bridgeExpander.accept(stack, bridged -> this.displaysByOutput.remove(bridged, display));
                            }
                        }
                    }
                    return removed;
                }
            } else {
                boolean removed = this.displaysNotCached.remove(display);
                if (removed) {
                    this.displaysNotCachedSnapshot = null;
                }
                return removed;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }
    
    @Override
    public void endReload() {
        if (!this.cache) return;
        lock.writeLock().lock();
        try {
            if (this.preprocessed) {
                InternalLogger.getInstance().error("DisplayCache#endReload called after preprocessed!");
            }
            
            InternalLogger.getInstance().debug("Processing %d displays for optimal lookup performance...", this.displaysNotCached.size());
            Stopwatch stopwatch = Stopwatch.createStarted();
            this.displaysCached = new ReferenceOpenHashSet<>(this.displaysNotCached.size());
            this.displaysByInput = createSetMultimap();
            this.displaysByOutput = createSetMultimap();
            for (Display display : this.displaysNotCached) {
                this.process(display);
            }
            this.displaysCached.addAll(this.displaysNotCached);
            this.displaysNotCached = Set.of();
            this.displaysNotCachedSnapshot = Set.of();
            this.preprocessed = true;
            InternalLogger.getInstance().debug("Processed displays for optimal lookup performance in %s.", stopwatch.stop());
        } finally {
            lock.writeLock().unlock();
        }
    }
    
    @Override
    public Set<Display> getDisplaysNotCached() {
        Set<Display> snapshot = this.displaysNotCachedSnapshot;
        if (snapshot != null) {
            return snapshot;
        }
        lock.readLock().lock();
        try {
            snapshot = this.displaysNotCachedSnapshot;
            if (snapshot != null) {
                return snapshot;
            }
            if (this.displaysNotCached.isEmpty()) {
                snapshot = Set.of();
            } else {
                snapshot = Collections.unmodifiableSet(new ReferenceOpenHashSet<>(this.displaysNotCached));
            }
            this.displaysNotCachedSnapshot = snapshot;
            return snapshot;
        } finally {
            lock.readLock().unlock();
        }
    }
    
    @Override
    public Set<Display> getDisplaysByInput(EntryStack<?> stack) {
        if (!this.cache || this.displaysByInput == null) return Collections.emptySet();
        return queryMap(this.displaysByInput, stack);
    }
    
    @Override
    public Set<Display> getDisplaysByOutput(EntryStack<?> stack) {
        if (!this.cache || this.displaysByOutput == null) return Collections.emptySet();
        return queryMap(this.displaysByOutput, stack);
    }
    
    @Override
    public boolean containsDisplayByInput(EntryStack<?> stack, Display display) {
        if (!this.cache || this.displaysByInput == null) return false;
        return containsInMap(this.displaysByInput, stack, display);
    }
    
    @Override
    public boolean containsDisplayByOutput(EntryStack<?> stack, Display display) {
        if (!this.cache || this.displaysByOutput == null) return false;
        return containsInMap(this.displaysByOutput, stack, display);
    }
    
    private Set<Display> queryMap(SetMultimap<EntryStack<?>, Display> map, EntryStack<?> stack) {
        lock.readLock().lock();
        try {
            Set<Display> direct = map.containsKey(stack) ? map.get(stack) : Collections.emptySet();
            Set<Display>[] combined = new Set[]{null};
            this.bridgeExpander.accept(stack, bridged -> {
                if (map.containsKey(bridged)) {
                    Set<Display> bridgedDisplays = map.get(bridged);
                    if (!bridgedDisplays.isEmpty()) {
                        if (combined[0] == null) {
                            combined[0] = new ReferenceOpenHashSet<>(direct.size() + bridgedDisplays.size());
                            combined[0].addAll(direct);
                        }
                        combined[0].addAll(bridgedDisplays);
                    }
                }
            });
            if (combined[0] != null) {
                return combined[0];
            }
            if (direct.isEmpty()) {
                return Collections.emptySet();
            }
            if (direct.size() == 1) {
                return Collections.singleton(direct.iterator().next());
            }
            return new ReferenceOpenHashSet<>(direct);
        } finally {
            lock.readLock().unlock();
        }
    }
    
    private boolean containsInMap(SetMultimap<EntryStack<?>, Display> map, EntryStack<?> stack, Display display) {
        lock.readLock().lock();
        try {
            if (map.containsEntry(stack, display)) {
                return true;
            }
            boolean[] found = {false};
            this.bridgeExpander.accept(stack, bridged -> {
                if (!found[0] && map.containsEntry(bridged, display)) {
                    found[0] = true;
                }
            });
            return found[0];
        } finally {
            lock.readLock().unlock();
        }
    }
    
    private void process(Display display) {
        for (EntryIngredient input : display.getInputEntries()) {
            for (EntryStack<?> stack : input) {
                this.displaysByInput.put(stack, display);
                this.bridgeExpander.accept(stack, bridged -> this.displaysByInput.put(bridged, display));
            }
        }
        for (EntryIngredient output : display.getOutputEntries()) {
            for (EntryStack<?> stack : output) {
                this.displaysByOutput.put(stack, display);
                this.bridgeExpander.accept(stack, bridged -> this.displaysByOutput.put(bridged, display));
            }
        }
    }
    
    private static SetMultimap<EntryStack<?>, Display> createSetMultimap() {
        return Multimaps.newSetMultimap(
                new Object2ObjectOpenCustomHashMap<>(5000, new Hash.Strategy<>() {
                    @Override
                    public int hashCode(EntryStack<?> stack) {
                        return Long.hashCode(EntryStacks.hashFuzzy(stack));
                    }
                    
                    @Override
                    public boolean equals(EntryStack<?> o1, EntryStack<?> o2) {
                        if (o1 == o2) return true;
                        if (o1 == null || o2 == null) return false;
                        if (o1.getType() != o2.getType()) return false;
                        return EntryStacks.equalsFuzzy(o1, o2);
                    }
                }),
                ReferenceOpenHashSet::new
        );
    }
}
