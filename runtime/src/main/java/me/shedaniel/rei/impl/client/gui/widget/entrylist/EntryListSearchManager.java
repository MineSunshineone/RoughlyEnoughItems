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

package me.shedaniel.rei.impl.client.gui.widget.entrylist;

import com.google.common.base.Predicates;
import com.google.common.base.Stopwatch;
import com.google.common.collect.Iterators;
import me.shedaniel.rei.api.client.config.ConfigManager;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.client.gui.config.EntryPanelOrdering;
import me.shedaniel.rei.api.client.registry.entry.CollapsibleEntryRegistry;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import me.shedaniel.rei.api.client.search.SearchFilter;
import me.shedaniel.rei.api.client.view.Views;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.impl.client.config.collapsible.CollapsibleConfigManager;
import me.shedaniel.rei.impl.client.search.AsyncSearchManager;
import me.shedaniel.rei.impl.client.search.collapsed.CollapsedEntriesCache;
import me.shedaniel.rei.impl.client.view.ViewsImpl;
import me.shedaniel.rei.impl.common.InternalLogger;
import me.shedaniel.rei.impl.common.entry.type.EntryRegistryImpl;
import me.shedaniel.rei.impl.common.entry.type.collapsed.CollapsedStack;
import me.shedaniel.rei.impl.common.entry.type.collapsed.CollapsibleEntryRegistryImpl;
import me.shedaniel.rei.impl.common.util.HNEntryStackWrapper;
import me.shedaniel.rei.impl.common.util.HashedEntryStackWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public class EntryListSearchManager {
    private static final Comparator<? super HashedEntryStackWrapper> ENTRY_NAME_COMPARER = Comparator.comparing(stack -> stack.unwrap().asFormatStrippedText().getString());
    // private static final Comparator<? super HashedEntryStackWrapper> ENTRY_GROUP_COMPARER = VersionAdapter.INSTANCE.getEntryGroupComparator();
    
    public static final EntryListSearchManager INSTANCE = new EntryListSearchManager();
    
    private final AsyncSearchManager searchManager = new AsyncSearchManager(EntryListSearchManager::getAllEntriesContextually, () -> {
        boolean checkCraftable = ConfigManager.getInstance().isCraftableOnlyEnabled();
        return checkCraftable ? ((ViewsImpl) Views.getInstance()).getCraftableEntriesPredicate() : Predicates.alwaysTrue();
    }, HashedEntryStackWrapper::normalize);
    
    private static List<HNEntryStackWrapper> getAllEntriesContextually(SearchFilter filter) {
        if (EntryRegistry.getInstance().isReloading()) return List.of();
        if (ConfigObject.getInstance().isHidingEntryPanelIfIdle() && filter.getFilter().isEmpty()) {
            return List.of();
        }
        
        return ((EntryRegistryImpl) EntryRegistry.getInstance()).getPreFilteredComplexList();
    }
    
    public void update(String searchTerm, boolean ignoreLastSearch, Consumer<List</*EntryStack<?> | CollapsedStack*/ Object>> update) {
        Stopwatch stopwatch = Stopwatch.createStarted();
        if (ignoreLastSearch) searchManager.markDirty();
        searchManager.updateFilter(searchTerm);
        if (searchManager.isDirty()) {
            searchManager.getAsync((list, filter) -> {
                if (!filter.getFilter().equals(searchTerm)) return;
                if (searchManager.filter == null || searchManager.filter != filter) return;
                InternalLogger.getInstance().log(ConfigObject.getInstance().doDebugSearchTimeRequired() ? Level.INFO : Level.TRACE, "Search \"%s\" Used [%s]: %s", filter.getFilter(), Thread.currentThread().toString(), stopwatch.toString());
                List</*EntryStack<?> | CollapsedStack*/ Object> finalList = collapse(copyAndOrder(list), () -> searchManager.filter != null && searchManager.filter == filter);
                
                InternalLogger.getInstance().log(ConfigObject.getInstance().doDebugSearchTimeRequired() ? Level.INFO : Level.TRACE, "Search \"%s\" Used and Applied [%s]: %s", filter.getFilter(), Thread.currentThread().toString(), stopwatch.stop().toString());
                
                Minecraft.getInstance().submit(() -> {
                    if (searchManager.filter == null || searchManager.filter != filter) return;
                    update.accept(finalList);
                });
            });
        }
    }
    
    private List<HashedEntryStackWrapper> copyAndOrder(List<HashedEntryStackWrapper> list) {
        EntryPanelOrdering ordering = ConfigObject.getInstance().getItemListOrdering();
        List<HashedEntryStackWrapper> result;
        if (ordering == EntryPanelOrdering.NAME) {
            int size = list.size();
            record NamedEntry(HashedEntryStackWrapper wrapper, String name) {}
            NamedEntry[] named = new NamedEntry[size];
            for (int i = 0; i < size; i++) {
                HashedEntryStackWrapper wrapper = list.get(i);
                named[i] = new NamedEntry(wrapper, wrapper.unwrap().asFormatStrippedText().getString());
            }
            Arrays.sort(named, Comparator.comparing(NamedEntry::name));
            result = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                result.add(named[i].wrapper());
            }
        } else {
            result = new ArrayList<>(list);
        }
        // if (ordering == EntryPanelOrdering.GROUPS)
            // result.sort(ENTRY_GROUP_COMPARER);
        if (!ConfigObject.getInstance().isItemListAscending()) {
            Collections.reverse(result);
        }
        
        return result;
    }
    
    private List</*EntryStack<?> | CollapsedStack*/ Object> collapse(List<HashedEntryStackWrapper> stacks, BooleanSupplier isValid) {
        CollapsibleEntryRegistryImpl collapsibleRegistry = (CollapsibleEntryRegistryImpl) CollapsibleEntryRegistry.getInstance();
        CollapsibleConfigManager.CollapsibleConfigObject collapsibleConfig = CollapsibleConfigManager.getInstance().getConfig();
        Set<Identifier> disabledGroups = collapsibleConfig.disabledGroups.isEmpty()
                ? Set.of()
                : new HashSet<>(collapsibleConfig.disabledGroups);
        
        Map<Identifier, CollapsibleEntryRegistryImpl.Entry> cachedEntries = new HashMap<>();
        List<CollapsibleEntryRegistryImpl.Entry> uncachedEntries = new ArrayList<>();
        
        for (CollapsibleEntryRegistryImpl.Entry entry : collapsibleRegistry.getEntries()) {
            if (!disabledGroups.contains(entry.getId())) {
                if (entry.canCache()) {
                    cachedEntries.put(entry.getId(), entry);
                } else {
                    uncachedEntries.add(entry);
                }
            }
        }
        
        for (CollapsibleEntryRegistryImpl.Entry entry : collapsibleRegistry.getCustomEntries()) {
            if (!disabledGroups.contains(entry.getId())) {
                if (entry.canCache()) {
                    cachedEntries.put(entry.getId(), entry);
                } else {
                    uncachedEntries.add(entry);
                }
            }
        }
        
        if (cachedEntries.isEmpty() && uncachedEntries.isEmpty()) return (List<Object>) (List<?>) new AbstractList<EntryStack<?>>() {
            
            @Override
            public int size() {
                return stacks.size();
            }
            
            @Override
            public EntryStack<?> get(int i) {
                return stacks.get(i).unwrap();
            }
            
            @Override
            public Iterator<EntryStack<?>> iterator() {
                return Iterators.transform(stacks.iterator(), HashedEntryStackWrapper::unwrap);
            }
        };
        if (!isValid.getAsBoolean()) return List.of();
        
        List</*EntryStack<?> | CollapsedStack*/ Object> list = new ArrayList<>(stacks.size() + 10);
        Map<CollapsibleEntryRegistryImpl.Entry, CollapsedStack> collapsedStacks = new IdentityHashMap<>();
        CollapsedEntriesCache collapsedCache = CollapsedEntriesCache.getInstance();
        boolean hasCached = !cachedEntries.isEmpty();
        boolean hasUncached = !uncachedEntries.isEmpty();
        
        int i = 0;
        
        for (HashedEntryStackWrapper wrapper : stacks) {
            long hashExact = wrapper.hashExact();
            EntryStack<?> stack = wrapper.unwrap();
            boolean matchedAny = false;
            
            if (hasCached) {
                Set<Identifier> locations = collapsedCache.getEntries(hashExact);
                if (locations != null) {
                    for (Identifier location : locations) {
                        CollapsibleEntryRegistryImpl.Entry entry = cachedEntries.get(location);
                        if (entry != null) {
                            CollapsedStack collapsed = collapsedStacks.get(entry);
                            if (collapsed == null) {
                                List<EntryStack<?>> ingredient = new ArrayList<>();
                                ingredient.add(stack);
                                collapsed = new CollapsedStack(ingredient, entry);
                                collapsedStacks.put(entry, collapsed);
                                list.add(collapsed);
                            } else {
                                collapsed.getIngredient().add(stack);
                            }
                            matchedAny = true;
                        }
                    }
                }
            }
            
            if (hasUncached) {
                for (int u = 0, un = uncachedEntries.size(); u < un; u++) {
                    CollapsibleEntryRegistryImpl.Entry entry = uncachedEntries.get(u);
                    if (entry.getMatcher().matches(stack, hashExact)) {
                        CollapsedStack collapsed = collapsedStacks.get(entry);
                        if (collapsed == null) {
                            List<EntryStack<?>> ingredient = new ArrayList<>();
                            ingredient.add(stack);
                            collapsed = new CollapsedStack(ingredient, entry);
                            collapsedStacks.put(entry, collapsed);
                            list.add(collapsed);
                        } else {
                            collapsed.getIngredient().add(stack);
                        }
                        matchedAny = true;
                    }
                }
            }
            
            if (i++ % 50 == 0 && !isValid.getAsBoolean()) return List.of();
            
            if (!matchedAny) {
                list.add(stack);
            }
        }
        
        return list;
    }
    
    public void clearCache() {
        searchManager.clear();
    }
    
    public AsyncSearchManager getSearchManager() {
        return searchManager;
    }
    
    public boolean matches(EntryStack<?> stack) {
        return searchManager.matches(stack);
    }
}
