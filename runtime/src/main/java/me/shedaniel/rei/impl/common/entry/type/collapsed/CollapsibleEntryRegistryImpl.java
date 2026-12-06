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

package me.shedaniel.rei.impl.common.entry.type.collapsed;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import me.shedaniel.rei.api.client.config.entry.EntryStackProvider;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.entry.CollapsibleEntryRegistry;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.CollectionUtils;
import me.shedaniel.rei.impl.client.config.collapsible.CollapsibleConfigManager;
import me.shedaniel.rei.impl.common.InternalLogger;
import me.shedaniel.rei.impl.common.util.HashedEntryStackWrapper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class CollapsibleEntryRegistryImpl implements CollapsibleEntryRegistry {
    private final Map<Identifier, Entry> entries = new LinkedHashMap<>();
    private volatile List<Entry> entriesSnapshot = List.of();
    private volatile boolean entriesDirty = false;
    private volatile List<Entry> customEntries = List.of();
    
    @Override
    public <T> void group(Identifier id, Component name, List<? extends EntryStack<? extends T>> stacks) {
        Objects.requireNonNull(stacks, "stacks");
        Entry old;
        synchronized (this.entries) {
            old = this.entries.put(id, new Entry(id, name, new ListMatcher(CollectionUtils.map(stacks, HashedEntryStackWrapper::new)), true));
            if (stacks.isEmpty()) {
                this.entries.remove(id);
            }
            this.entriesDirty = true;
        }
        InternalLogger.getInstance().debug("Added collapsible entry group [%s] %s with %d entries", id, name.getString(), stacks.size());
        if (old != null) {
            InternalLogger.getInstance().warn("Overwritten collapsible entry group [%s] %s with %d entries", id, name.getString(), stacks.size());
        }
        if (stacks.isEmpty()) {
            InternalLogger.getInstance().warn("Collapsible entry group [%s] %s has no entries, ignoring.", id, name.getString());
        }
    }
    
    @Override
    public void group(Identifier id, Component name, Predicate<? extends EntryStack<?>> predicate) {
        Objects.requireNonNull(predicate, "predicate");
        Entry old;
        synchronized (this.entries) {
            old = this.entries.put(id, new Entry(id, name, (stack, hashExact) -> ((Predicate<EntryStack<?>>) predicate).test(stack), false));
            this.entriesDirty = true;
        }
        InternalLogger.getInstance().debug("Added collapsible entry group [%s] %s with dynamic predicate", id, name.getString());
        if (old != null) {
            InternalLogger.getInstance().warn("Overwritten collapsible entry group [%s] %s with dynamic predicate", id, name.getString());
        }
    }
    
    @Override
    public void startReload() {
        synchronized (this.entries) {
            this.entries.clear();
            this.entriesSnapshot = List.of();
            this.entriesDirty = false;
        }
    }
    
    @Override
    public void endReload() {
        List<Entry> snapshot;
        synchronized (this.entries) {
            snapshot = List.copyOf(this.entries.values());
            this.entriesSnapshot = snapshot;
            this.entriesDirty = false;
        }
        this.recollectCustomEntries();
        InternalLogger.getInstance().debug("Registered %d collapsible entry groups: %s", snapshot.size(),
                snapshot.stream().map(entry -> entry.getName().getString()).collect(Collectors.joining(", ")));
    }
    
    @Override
    public void acceptPlugin(REIClientPlugin plugin) {
        plugin.registerCollapsibleEntries(this);
    }
    
    public void recollectCustomEntries() {
        InternalLogger.getInstance().debug("Recollecting custom collapsible entry groups");
        List<Entry> nextCustomEntries = new ArrayList<>();
        for (CollapsibleConfigManager.CustomGroup customEntry : CollapsibleConfigManager.getInstance().getConfig().customGroups) {
            List<HashedEntryStackWrapper> stacks = CollectionUtils.filterAndMap(customEntry.stacks, EntryStackProvider::isValid, provider -> new HashedEntryStackWrapper(provider.provide()));
            Entry entry = new Entry(customEntry.id, Component.literal(customEntry.name),
                    new ListMatcher(stacks), false);
            nextCustomEntries.add(entry);
            InternalLogger.getInstance().debug("Added custom collapsible entry group [%s] %s with %d entries", entry.getId(), entry.getName().getString(), stacks.size());
        }
        List<Entry> immutable = List.copyOf(nextCustomEntries);
        this.customEntries = immutable;
        InternalLogger.getInstance().debug("Registered %d custom collapsible entry groups: %s", immutable.size(),
                immutable.stream().map(entry -> entry.getName().getString()).collect(Collectors.joining(", ")));
    }
    
    public Collection<Entry> getEntries() {
        if (this.entriesDirty) {
            synchronized (this.entries) {
                if (this.entriesDirty) {
                    this.entriesSnapshot = List.copyOf(this.entries.values());
                    this.entriesDirty = false;
                }
            }
        }
        return this.entriesSnapshot;
    }
    
    public List<Entry> getCustomEntries() {
        return this.customEntries;
    }
    
    public static class Entry {
        private final Identifier id;
        private final Component name;
        private final Matcher matcher;
        private boolean canCache;
        private boolean expanded;
        
        public Entry(Identifier id, Component name, Matcher matcher, boolean canCache) {
            this.id = id;
            this.name = name;
            this.matcher = matcher;
            this.canCache = canCache;
        }
        
        public Identifier getId() {
            return id;
        }
        
        public String getModId() {
            return id.getNamespace();
        }
        
        public Component getName() {
            return name;
        }
        
        public Matcher getMatcher() {
            return matcher;
        }
        
        public boolean canCache() {
            return canCache;
        }
        
        public boolean isExpanded() {
            return expanded;
        }
        
        public void setExpanded(boolean expanded) {
            this.expanded = expanded;
        }
    }
    
    
    @FunctionalInterface
    public interface Matcher {
        boolean matches(EntryStack<?> stack, long hashExact);
    }
    
    public static class ListMatcher implements Matcher {
        private final LongSet hashes;
        
        public ListMatcher(List<? extends HashedEntryStackWrapper> stacks) {
            LongOpenHashSet set = new LongOpenHashSet(stacks.size());
            for (HashedEntryStackWrapper wrapper : stacks) {
                set.add(wrapper.hashExact());
            }
            this.hashes = LongSets.unmodifiable(set);
        }
        
        public LongSet getHashes() {
            return this.hashes;
        }
        
        @Override
        public boolean matches(EntryStack<?> stack, long hashExact) {
            return this.hashes.contains(hashExact);
        }
    }
}
