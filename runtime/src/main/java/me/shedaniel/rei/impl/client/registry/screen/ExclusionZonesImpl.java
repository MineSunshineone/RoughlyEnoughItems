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

package me.shedaniel.rei.impl.client.registry.screen;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Lists;
import com.google.common.collect.Multimap;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.config.DisplayPanelLocation;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZonesProvider;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.impl.common.InternalLogger;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionResult;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@ApiStatus.Internal
@Environment(EnvType.CLIENT)
public class ExclusionZonesImpl implements ExclusionZones {
    private static final Comparator<? super Rectangle> RECTANGLE_COMPARER = Comparator.comparingLong(Rectangle::hashCode);
    
    private long lastArea = -1;
    private final Multimap<Class<?>, Function<Screen, Collection<Rectangle>>> list = HashMultimap.create();
    private final Map<Class<?>, List<Function<Screen, Collection<Rectangle>>>> resolvedProvidersCache = new ConcurrentHashMap<>();
    @Nullable
    private Screen cachedScreen = null;
    @Nullable
    private List<Rectangle> cachedZones = null;
    
    public void invalidateFrameCache() {
        this.cachedScreen = null;
        this.cachedZones = null;
    }
    
    private List<Function<Screen, Collection<Rectangle>>> getProviders(Class<?> screenClass) {
        List<Function<Screen, Collection<Rectangle>>> cached = resolvedProvidersCache.get(screenClass);
        if (cached != null) {
            return cached;
        }
        List<Function<Screen, Collection<Rectangle>>> resolved = new ArrayList<>();
        synchronized (list) {
            for (Map.Entry<Class<?>, Collection<Function<Screen, Collection<Rectangle>>>> entry : list.asMap().entrySet()) {
                if (entry.getKey().isAssignableFrom(screenClass)) {
                    resolved.addAll(entry.getValue());
                }
            }
        }
        List<Function<Screen, Collection<Rectangle>>> snapshot = resolved.isEmpty() ? List.of() : List.copyOf(resolved);
        resolvedProvidersCache.put(screenClass, snapshot);
        return snapshot;
    }
    
    private List<Rectangle> computeZones(Class<?> screenClass, Screen screen) {
        List<Function<Screen, Collection<Rectangle>>> providers = getProviders(screenClass);
        if (providers.isEmpty()) {
            return List.of();
        }
        List<Rectangle> rectangles = null;
        for (int i = 0, size = providers.size(); i < size; i++) {
            Collection<Rectangle> provided = providers.get(i).apply(screen);
            if (provided != null && !provided.isEmpty()) {
                if (rectangles == null) {
                    rectangles = new ArrayList<>(provided.size());
                }
                for (Rectangle zone : provided) {
                    if (zone != null) {
                        rectangles.add(zone);
                    }
                }
            }
        }
        return rectangles == null ? List.of() : rectangles;
    }
    
    private List<Rectangle> getSnapshotForScreen(Screen screen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isSameThread()) {
            if (screen == this.cachedScreen && this.cachedZones != null) {
                return this.cachedZones;
            }
            List<Rectangle> computed = computeZones(screen.getClass(), screen);
            this.cachedScreen = screen;
            this.cachedZones = computed;
            return computed;
        }
        return computeZones(screen.getClass(), screen);
    }
    
    @Override
    public <R extends Screen> boolean isHandingScreen(Class<R> screen) {
        return Screen.class.isAssignableFrom(screen);
    }
    
    @Override
    public double getPriority() {
        return -5.0;
    }
    
    @Override
    public InteractionResult isInZone(double mouseX, double mouseY) {
        Screen screen = Minecraft.getInstance().gui.screen();
        if (screen == null) {
            return InteractionResult.PASS;
        }
        
        List<Rectangle> zones = getSnapshotForScreen(screen);
        for (int i = 0, size = zones.size(); i < size; i++) {
            Rectangle zone = zones.get(i);
            if (zone != null && zone.contains(mouseX, mouseY)) {
                return InteractionResult.FAIL;
            }
        }
        
        return InteractionResult.PASS;
    }
    
    @Override
    public boolean shouldRecalculateArea(DisplayPanelLocation location, Rectangle rectangle) {
        long current = currentHashCode(location);
        if (lastArea == current)
            return false;
        lastArea = current;
        return true;
    }
    
    private long currentHashCode(DisplayPanelLocation location) {
        Screen screen = Minecraft.getInstance().gui.screen();
        if (screen == null) {
            return areasHashCode(List.of());
        }
        return areasHashCode(getSnapshotForScreen(screen));
    }
    
    @Override
    @Deprecated
    public List<Rectangle> getExclusionZones(Class<?> currentScreenClass, boolean sort) {
        return getExclusionZones(currentScreenClass, Minecraft.getInstance().gui.screen(), sort);
    }
    
    @Override
    public List<Rectangle> getExclusionZones(Screen screen, boolean sort) {
        if (screen == null) return Lists.newArrayList();
        return getExclusionZones(screen.getClass(), screen, sort);
    }
    
    public List<Rectangle> getExclusionZones(Class<?> screenClass, Screen screen, boolean sort) {
        if (screen == null || screenClass == null || !screenClass.isAssignableFrom(screen.getClass())) {
            return Lists.newArrayList();
        }
        
        List<Rectangle> source = screenClass == screen.getClass()
                ? getSnapshotForScreen(screen)
                : computeZones(screenClass, screen);
        List<Rectangle> rectangles = new ArrayList<>(source);
        if (sort) {
            rectangles.sort(RECTANGLE_COMPARER);
        }
        return rectangles;
    }
    
    @Override
    public int getZonesCount() {
        synchronized (list) {
            return list.size();
        }
    }
    
    @Override
    public <T> void register(Class<? extends T> screenClass, ExclusionZonesProvider<? extends T> provider) {
        synchronized (list) {
            list.put(screenClass, screen -> ((ExclusionZonesProvider<T>) provider).provide((T) screen));
        }
        resolvedProvidersCache.clear();
        invalidateFrameCache();
        
        InternalLogger.getInstance().debug("Added exclusion zones provider: %s for %s", provider, screenClass.getName());
        if (!PluginManager.areAnyReloading()) {
            InternalLogger.getInstance().warn("Detected ExclusionZonesImpl modification at runtime, this may cause issues, a single ExclusionZonesProvider can dynamically provide boundaries instead!", new RuntimeException());
        }
    }
    
    private long areasHashCode(List<Rectangle> exclusionZones) {
        int hashCode = 31;
        for (int i = 0, size = exclusionZones.size(); i < size; i++) {
            Rectangle e = exclusionZones.get(i);
            hashCode = 31 * hashCode + (e == null ? 0 : e.hashCode());
        }
        return hashCode;
    }
    
}
