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

package me.shedaniel.rei.forge;

import com.google.common.base.Suppliers;
import com.google.common.collect.Iterables;
import com.google.common.collect.Iterators;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.common.plugins.PluginManager;
import me.shedaniel.rei.api.common.plugins.PluginView;
import me.shedaniel.rei.api.common.plugins.REICommonPlugin;
import me.shedaniel.rei.api.common.plugins.REIPluginProvider;
import me.shedaniel.rei.impl.init.PluginDetector;
import me.shedaniel.rei.plugin.client.DefaultClientPlugin;
import me.shedaniel.rei.plugin.client.runtime.DefaultClientRuntimePlugin;
import me.shedaniel.rei.plugin.client.runtime.HideIngredientsFromTagsPlugin;
import me.shedaniel.rei.plugin.common.forge.DefaultPluginImpl;
import me.shedaniel.rei.plugin.common.runtime.DefaultRuntimePlugin;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Supplier;

public class PluginDetectorImpl implements PluginDetector {
    private static <P extends me.shedaniel.rei.api.common.plugins.REIPlugin<?>> REIPluginProvider<P> wrapPlugin(List<String> modId, REIPluginProvider<P> plugin) {
        return new REIPluginProvider<P>() {
            final String nameSuffix = " [" + String.join(", ", modId) + "]";
            
            @Override
            public Collection<P> provide() {
                return plugin.provide();
            }
            
            @Override
            public Class<P> getPluginProviderClass() {
                return plugin.getPluginProviderClass();
            }
            
            @Override
            public String getPluginProviderName() {
                return plugin.getPluginProviderName() + nameSuffix;
            }
        };
    }
    
    private static final Supplier<List<Map.Entry<REIPluginProvider<me.shedaniel.rei.api.common.plugins.REIPlugin<?>>, List<String>>>> loaderProvided =
            Suppliers.memoize(() -> getPluginsLoader(REIPluginLoader.class));
    private static final Supplier<List<Map.Entry<REIPluginProvider<me.shedaniel.rei.api.common.plugins.REIPlugin<?>>, List<String>>>> loaderProvidedCommon =
            Suppliers.memoize(() -> getPluginsLoader(REIPluginLoaderCommon.class));
    private static final Supplier<List<Map.Entry<REIPluginProvider<me.shedaniel.rei.api.common.plugins.REIPlugin<?>>, List<String>>>> loaderProvidedDist;
    
    static {
        Supplier<List<Map.Entry<REIPluginProvider<me.shedaniel.rei.api.common.plugins.REIPlugin<?>>, List<String>>>> dist;
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            dist = Suppliers.memoize(() -> getPluginsLoader(REIPluginLoaderClient.class));
        } else if (FMLEnvironment.getDist() == Dist.DEDICATED_SERVER) {
            dist = Suppliers.memoize(() -> getPluginsLoader(REIPluginLoaderDedicatedServer.class));
        } else throw new IllegalStateException("Unknown environment: " + FMLEnvironment.getDist());
        loaderProvidedDist = dist;
    }
    
    @NotNull
    private static <T, P extends me.shedaniel.rei.api.common.plugins.REIPlugin<?>> List<Map.Entry<REIPluginProvider<P>, List<String>>> getPluginsLoader(Class<T> annotation) {
        List<Map.Entry<REIPluginProvider<P>, List<String>>> list = new ArrayList<>();
        AnnotationUtils.<T, REIPluginProvider<P>>scanAnnotation(annotation, REIPluginProvider.class::isAssignableFrom, (modId, provider, clazz) -> {
            try {
                REIPluginProvider<P> instance = provider.get();
                if (instance != null) {
                    list.add(new AbstractMap.SimpleEntry<>(instance, modId));
                }
            } catch (Throwable throwable) {
                AnnotationUtils.LOGGER.error("Failed to load plugin loader: " + clazz.getName(), throwable);
            }
        });
        return list;
    }

    private static <P extends me.shedaniel.rei.api.common.plugins.REIPlugin<P>> void registerScannedPlugin(
            PluginView<P> view, List<String> modId, Supplier<P> pluginSupplier, Class<P> clazz) {
        try {
            P instance = pluginSupplier.get();
            if (instance != null) {
                view.registerPlugin(wrapPlugin(modId, instance));
            }
        } catch (Throwable throwable) {
            AnnotationUtils.LOGGER.error("Failed to register plugin: " + clazz.getName() + " [" + String.join(", ", modId) + "]", throwable);
        }
    }

    private static <P extends me.shedaniel.rei.api.common.plugins.REIPlugin<P>> void registerLoaderPlugins(
            PluginView<P> view,
            List<Map.Entry<REIPluginProvider<me.shedaniel.rei.api.common.plugins.REIPlugin<?>>, List<String>>> entries,
            Class<P> pluginClass) {
        for (Map.Entry<REIPluginProvider<me.shedaniel.rei.api.common.plugins.REIPlugin<?>>, List<String>> entry : entries) {
            if (entry.getKey() == null) continue;
            try {
                view.registerPlugin(wrapPlugin(entry.getValue(), wrapAndFilter(entry.getKey(), pluginClass)));
            } catch (Throwable throwable) {
                AnnotationUtils.LOGGER.error("Failed to register plugin loader [" + String.join(", ", entry.getValue()) + "]", throwable);
            }
        }
    }
    
    @Override
    public void detectCommonPlugins() {
        PluginView<REICommonPlugin> view = PluginView.getInstance();
        view.registerPlugin(wrapPlugin(Collections.singletonList("roughlyenoughitems"), new DefaultPluginImpl()));
        view.registerPlugin(wrapPlugin(Collections.singletonList("roughlyenoughitems"), new DefaultRuntimePlugin()));
        
        // Legacy Annotation
        AnnotationUtils.<REIPlugin, REICommonPlugin>scanAnnotation(REIPlugin.class, REICommonPlugin.class::isAssignableFrom, (modId, plugin, clazz) -> {
            registerScannedPlugin(view, modId, plugin, clazz);
        });
        
        // Common plugins
        AnnotationUtils.<REIPluginCommon, REICommonPlugin>scanAnnotation(REIPluginCommon.class, REICommonPlugin.class::isAssignableFrom, (modId, plugin, clazz) -> {
            registerScannedPlugin(view, modId, plugin, clazz);
        });
        
        // Dist plugins
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            AnnotationUtils.<REIPluginClient, REICommonPlugin>scanAnnotation(REIPluginClient.class, REICommonPlugin.class::isAssignableFrom, (modId, plugin, clazz) -> {
                registerScannedPlugin(view, modId, plugin, clazz);
            });
        } else if (FMLEnvironment.getDist() == Dist.DEDICATED_SERVER) {
            AnnotationUtils.<REIPluginDedicatedServer, REICommonPlugin>scanAnnotation(REIPluginDedicatedServer.class, REICommonPlugin.class::isAssignableFrom, (modId, plugin, clazz) -> {
                registerScannedPlugin(view, modId, plugin, clazz);
            });
        }
        
        // Loaders
        registerLoaderPlugins(view, loaderProvided.get(), REICommonPlugin.class);
        registerLoaderPlugins(view, loaderProvidedCommon.get(), REICommonPlugin.class);
        registerLoaderPlugins(view, loaderProvidedDist.get(), REICommonPlugin.class);
    }

    @Override
    public Supplier<Runnable> detectClientPlugins() {
        return () -> () -> {
            if (FMLEnvironment.getDist() == Dist.CLIENT) {
                PluginView<REIClientPlugin> view = PluginView.getClientInstance();
                view.registerPlugin(wrapPlugin(Collections.singletonList("roughlyenoughitems"), new DefaultClientPlugin()));
                view.registerPlugin(wrapPlugin(Collections.singletonList("roughlyenoughitems"), new DefaultClientRuntimePlugin()));
                view.registerPlugin(wrapPlugin(Collections.singletonList("roughlyenoughitems"), new HideIngredientsFromTagsPlugin()));

                // Legacy Annotation
                AnnotationUtils.<REIPlugin, REIClientPlugin>scanAnnotation(REIPlugin.class, REIClientPlugin.class::isAssignableFrom, (modId, plugin, clazz) -> {
                    registerScannedPlugin(view, modId, plugin, clazz);
                });

                // Common plugins
                AnnotationUtils.<REIPluginCommon, REIClientPlugin>scanAnnotation(REIPluginCommon.class, REIClientPlugin.class::isAssignableFrom, (modId, plugin, clazz) -> {
                    registerScannedPlugin(view, modId, plugin, clazz);
                });

                // Dist plugins
                AnnotationUtils.<REIPluginClient, REIClientPlugin>scanAnnotation(REIPluginClient.class, REIClientPlugin.class::isAssignableFrom, (modId, plugin, clazz) -> {
                    registerScannedPlugin(view, modId, plugin, clazz);
                });

                // Loaders
                registerLoaderPlugins(view, loaderProvided.get(), REIClientPlugin.class);
                registerLoaderPlugins(view, loaderProvidedCommon.get(), REIClientPlugin.class);
                registerLoaderPlugins(view, loaderProvidedDist.get(), REIClientPlugin.class);
            }
        };

    }
    
    private static <P extends me.shedaniel.rei.api.common.plugins.REIPlugin<P>> REIPluginProvider<P> wrapAndFilter(REIPluginProvider<?> provider, Class<P> clazz) {
        return new REIPluginProvider<>() {
            @Override
            public Collection<P> provide() {
                return new AbstractCollection<>() {
                    @Override
                    public Iterator<P> iterator() {
                        return Iterables.filter(provider.provide(), clazz).iterator();
                    }
                    
                    @Override
                    public int size() {
                        return Iterators.size(iterator());
                    }
                };
            }
            
            @Override
            public Class<P> getPluginProviderClass() {
                return clazz;
            }
            
            @Override
            public String getPluginProviderName() {
                return provider.getPluginProviderName();
            }
        };
    }
}
