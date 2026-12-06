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

package me.shedaniel.rei.impl.client.search.argument;

import com.google.common.collect.Lists;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.common.util.CollectionUtils;
import me.shedaniel.rei.impl.client.search.argument.type.ArgumentType;
import me.shedaniel.rei.impl.client.util.ThreadCreator;
import me.shedaniel.rei.impl.common.InternalLogger;
import me.shedaniel.rei.impl.common.util.HashedEntryStackWrapper;
import net.minecraft.util.*;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class ArgumentCache {
    public static final ExecutorService EXECUTOR_SERVICE = new ThreadCreator("REI-Cache").asService(2);
    private static final int FAST_CACHE_SIZE = 16;
    private final AtomicReferenceArray<StripedLong2ObjectMap> fastCache = new AtomicReferenceArray<>(FAST_CACHE_SIZE);
    private final ConcurrentHashMap<Integer, StripedLong2ObjectMap> overflowCache = new ConcurrentHashMap<>();
    private volatile boolean nonEmpty = false;
    public Long prepareStart = null;
    public List<HashedEntryStackWrapper> prepareStacks = null;
    public CurrentStep currentStep = null;
    
    public StripedLong2ObjectMap getSearchCache(ArgumentType<?, ?> argumentType) {
        int argumentIndex = argumentType.getIndex();
        if (argumentIndex >= 0 && argumentIndex < FAST_CACHE_SIZE) {
            StripedLong2ObjectMap map = fastCache.get(argumentIndex);
            if (map != null) return map;
            StripedLong2ObjectMap created = new StripedLong2ObjectMap();
            if (fastCache.compareAndSet(argumentIndex, null, created)) {
                nonEmpty = true;
                return created;
            }
            return fastCache.get(argumentIndex);
        }
        nonEmpty = true;
        return overflowCache.computeIfAbsent(argumentIndex, k -> new StripedLong2ObjectMap());
    }
    
    public void prepareFilter(Collection<HashedEntryStackWrapper> stacks, Collection<ArgumentType<?, ?>> argumentTypes) {
        this.prepareFilter(stacks, argumentTypes, null);
    }
    
    public void prepareFilter(Collection<HashedEntryStackWrapper> stacks, Collection<ArgumentType<?, ?>> argumentTypes, @Nullable Executor executor) {
        if (currentStep != null) return;
        try {
            prepareStart = Util.getEpochMillis();
            List<StripedLong2ObjectMap> caches = CollectionUtils.map(argumentTypes, this::getSearchCache);
            prepareStacks = CollectionUtils.filterToList(stacks, stack -> {
                long hash = stack.hashExact();
                for (StripedLong2ObjectMap cache : caches) {
                    if (!cache.containsKey(hash)) {
                        return true;
                    }
                }
                
                return false;
            });
            if (prepareStacks.isEmpty()) {
                return;
            }
            InternalLogger.getInstance().log(ConfigObject.getInstance().doDebugSearchTimeRequired() ? Level.INFO : Level.TRACE, "Preparing " + (prepareStacks.size() * argumentTypes.size()) + " stacks for search arguments");
            currentStep = new CurrentStep(0, argumentTypes.size());
            int searchPartitionSize = ConfigObject.getInstance().getAsyncSearchPartitionSize();
            boolean async = ConfigObject.getInstance().shouldAsyncSearch() && prepareStacks.size() > searchPartitionSize * 4;
            this.cache(argumentTypes, async ? executor : Runnable::run);
        } finally {
            prepareStart = null;
            prepareStacks = null;
            currentStep = null;
        }
    }
    
    private void cache(Collection<ArgumentType<?, ?>> argumentTypes, @Nullable Executor executor) {
        int searchPartitionSize = ConfigObject.getInstance().getAsyncSearchPartitionSize();
        List<CompletableFuture<Long2ObjectOpenHashMap<Object>>> futures = Lists.newArrayList();
        AtomicInteger sum = new AtomicInteger(0);
        
        for (ArgumentType<?, ?> argumentType : argumentTypes) {
            StripedLong2ObjectMap cacheMap = getSearchCache(argumentType);
            CurrentStep.Step currentStage = currentStep.steps[currentStep.step] = new CurrentStep.Step(0, prepareStacks.size());
            currentStep.step++;
            
            for (Collection<HashedEntryStackWrapper> partitionStacks : CollectionUtils.partition(prepareStacks, searchPartitionSize)) {
                futures.add(CompletableFuture.supplyAsync(() -> {
                            return cacheStacks(argumentType, cacheMap, partitionStacks);
                        }, Objects.requireNonNullElse(executor, EXECUTOR_SERVICE))
                        .whenComplete((map, throwable) -> {
                            if (map != null) {
                                int size = map.size();
                                synchronized (currentStage) {
                                    currentStage.stacks += size;
                                }
                                cacheMap.putAll(map);
                                sum.addAndGet(size);
                            }
                        }));
            }
        }
        
        try {
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).get(90, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            e.printStackTrace();
        } catch (InterruptedException ignore) {
        } finally {
            InternalLogger.getInstance().log(ConfigObject.getInstance().doDebugSearchTimeRequired() ? Level.INFO : Level.TRACE, "Prepared " + sum.get() + " / " + (prepareStacks.size() * argumentTypes.size()) + " stacks for search arguments in " + (Util.getEpochMillis() - prepareStart) + "ms");
        }
    }
    
    private static Long2ObjectOpenHashMap<Object> cacheStacks(ArgumentType<?, ?> argumentType, StripedLong2ObjectMap cacheMap,
            Collection<HashedEntryStackWrapper> stacks) {
        Long2ObjectOpenHashMap<Object> out = new Long2ObjectOpenHashMap<>(stacks.size());
        for (HashedEntryStackWrapper stack : stacks) {
            long hash = stack.hashExact();
            if (cacheMap.get(hash) == null) {
                try {
                    Object data = argumentType.cacheData(stack.unwrap());
                    out.put(hash, data == null ? Argument.NO_CACHE : data);
                } catch (Throwable ignored) {
                }
            }
        }
        return out;
    }
    
    public boolean isEmpty() {
        return !nonEmpty;
    }
    
    public static final class StripedLong2ObjectMap {
        private static final int STRIPE_COUNT = 16;
        private static final int STRIPE_MASK = STRIPE_COUNT - 1;
        @SuppressWarnings("unchecked")
        private final Long2ObjectOpenHashMap<Object>[] stripes = new Long2ObjectOpenHashMap[STRIPE_COUNT];
        private final ReentrantReadWriteLock[] locks = new ReentrantReadWriteLock[STRIPE_COUNT];
        
        public StripedLong2ObjectMap() {
            for (int i = 0; i < STRIPE_COUNT; i++) {
                stripes[i] = new Long2ObjectOpenHashMap<>();
                locks[i] = new ReentrantReadWriteLock();
            }
        }
        
        private static int stripeIndex(long key) {
            long h = key ^ (key >>> 32);
            return (int) (h ^ (h >>> 16)) & STRIPE_MASK;
        }
        
        @Nullable
        public Object get(long key) {
            int idx = stripeIndex(key);
            ReentrantReadWriteLock.ReadLock lock = locks[idx].readLock();
            lock.lock();
            try {
                return stripes[idx].get(key);
            } finally {
                lock.unlock();
            }
        }
        
        public boolean containsKey(long key) {
            int idx = stripeIndex(key);
            ReentrantReadWriteLock.ReadLock lock = locks[idx].readLock();
            lock.lock();
            try {
                return stripes[idx].containsKey(key);
            } finally {
                lock.unlock();
            }
        }
        
        public void put(long key, Object value) {
            int idx = stripeIndex(key);
            ReentrantReadWriteLock.WriteLock lock = locks[idx].writeLock();
            lock.lock();
            try {
                stripes[idx].put(key, value);
            } finally {
                lock.unlock();
            }
        }
        
        public void putAll(Long2ObjectOpenHashMap<Object> map) {
            if (map.isEmpty()) return;
            ObjectIterator<Long2ObjectMap.Entry<Object>> iterator = map.long2ObjectEntrySet().fastIterator();
            while (iterator.hasNext()) {
                Long2ObjectMap.Entry<Object> entry = iterator.next();
                put(entry.getLongKey(), entry.getValue());
            }
        }
    }
    
    public static class CurrentStep {
        public int step;
        public final int totalSteps;
        public final Step[] steps;
        
        public CurrentStep(int step, int totalSteps) {
            this.step = step;
            this.totalSteps = totalSteps;
            this.steps = new Step[totalSteps];
        }
        
        public static class Step {
            public int stacks;
            public int totalStacks;
            
            public Step(int stacks, int totalStacks) {
                this.stacks = stacks;
                this.totalStacks = totalStacks;
            }
        }
    }
}
