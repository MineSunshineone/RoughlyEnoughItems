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

import com.mojang.serialization.Lifecycle;
import me.shedaniel.rei.impl.Internals;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

public class ClientRecipeFallbackTest {
    @Test
    void buildReadOnlyLookupsPreservesServerTagsAndOverlaysMissingLocalTags() {
        ResourceKey<Registry<String>> registryKey = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("minecraft", "test_item"));
        MappedRegistry<String> registry = new MappedRegistry<>(registryKey, Lifecycle.stable());

        ResourceKey<String> alphaKey = ResourceKey.create(registryKey, Identifier.fromNamespaceAndPath("minecraft", "alpha"));
        ResourceKey<String> betaKey = ResourceKey.create(registryKey, Identifier.fromNamespaceAndPath("minecraft", "beta"));
        ResourceKey<String> gammaKey = ResourceKey.create(registryKey, Identifier.fromNamespaceAndPath("minecraft", "gamma"));

        Holder.Reference<String> alpha = registry.register(alphaKey, "alpha", RegistrationInfo.BUILT_IN);
        Holder.Reference<String> beta = registry.register(betaKey, "beta", RegistrationInfo.BUILT_IN);
        Holder.Reference<String> gamma = registry.register(gammaKey, "gamma", RegistrationInfo.BUILT_IN);
        registry.freeze();

        // Simulate server-synced tags: a custom server tag (#tnts:custom_server_tag) and a
        // server-customized tag (#minecraft:shared_tag -> [alpha]).
        TagKey<String> serverOnlyTag = TagKey.create(registryKey, Identifier.fromNamespaceAndPath("tnts", "custom_server_tag"));
        TagKey<String> sharedTag = TagKey.create(registryKey, Identifier.fromNamespaceAndPath("minecraft", "shared_tag"));
        TagKey<String> localOnlyTag = TagKey.create(registryKey, Identifier.fromNamespaceAndPath("mod", "local_only_tag"));

        registry.prepareTagReload(new TagLoader.LoadResult<>(registryKey, Map.of(
                serverOnlyTag, List.of(alpha, beta),
                sharedTag, List.of(alpha)
        ))).apply();

        // Local client data pack defines a different #minecraft:shared_tag ([beta]) and a
        // client-only #mod:local_only_tag ([gamma]), and does NOT know about #tnts:custom_server_tag.
        ResourceManager localDataManager = inMemoryResources(Map.of(
                Identifier.fromNamespaceAndPath("minecraft", "tags/test_item/shared_tag.json"),
                "{\"values\":[\"minecraft:beta\"]}",
                Identifier.fromNamespaceAndPath("mod", "tags/test_item/local_only_tag.json"),
                "{\"values\":[\"minecraft:gamma\"]}"
        ));

        RegistryAccess registryAccess = new RegistryAccess.ImmutableRegistryAccess(List.of(registry));
        List<HolderLookup.RegistryLookup<?>> lookups = ClientRecipeFallback.buildReadOnlyLookups(localDataManager, registryAccess);

        assertFalse(Internals.isTagCaptureSuppressed(), "Tag capture suppression must be cleared after loading");

        // 1. Live server registry MUST NOT be mutated: custom server tag still exists and is bound.
        Optional<HolderSet.Named<String>> liveServerOnly = registry.get(serverOnlyTag);
        assertTrue(liveServerOnly.isPresent(), "Custom server tag must not be wiped from live registry");
        assertTrue(liveServerOnly.get().isBound());
        assertEquals(List.of(alpha, beta), liveServerOnly.get().stream().toList());

        Optional<HolderSet.Named<String>> liveShared = registry.get(sharedTag);
        assertTrue(liveShared.isPresent());
        assertEquals(List.of(alpha), liveShared.get().stream().toList(), "Server-synced tag must not be overwritten by local data pack");

        assertTrue(registry.get(localOnlyTag).isEmpty(), "Local-only tag must not leak into live registry");

        // 2. Returned read-only lookup preserves server tags AND exposes the local-only fallback tag.
        assertEquals(1, lookups.size());
        @SuppressWarnings("unchecked")
        HolderLookup.RegistryLookup<String> lookup = (HolderLookup.RegistryLookup<String>) lookups.get(0);

        assertEquals(List.of(alpha, beta), lookup.get(serverOnlyTag).orElseThrow().stream().toList());
        assertEquals(List.of(alpha), lookup.get(sharedTag).orElseThrow().stream().toList());

        HolderSet.Named<String> localSet = lookup.get(localOnlyTag).orElseThrow();
        assertTrue(localSet.isBound());
        assertEquals(List.of(gamma), localSet.stream().toList());
        assertTrue(localSet.contains(gamma));
        assertFalse(localSet.contains(alpha));
        assertTrue(localSet.canSerializeIn(registry));
        assertTrue(localSet.canSerializeIn(lookup));
    }

    @Test
    void buildReadOnlyLookupsSkipsRegistriesWithoutTagResources() {
        ResourceKey<Registry<String>> emptyRegistryKey = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("minecraft", "no_tags_registry"));
        MappedRegistry<String> emptyRegistry = new MappedRegistry<>(emptyRegistryKey, Lifecycle.stable());
        emptyRegistry.freeze();

        ResourceManager emptyManager = inMemoryResources(Map.of());
        RegistryAccess registryAccess = new RegistryAccess.ImmutableRegistryAccess(List.of(emptyRegistry));
        List<HolderLookup.RegistryLookup<?>> lookups = ClientRecipeFallback.buildReadOnlyLookups(emptyManager, registryAccess);

        assertEquals(1, lookups.size());
        assertSame(emptyRegistry, lookups.get(0), "Registries with no local tag files should be returned directly without wrapping");
    }

    private static ResourceManager inMemoryResources(Map<Identifier, String> files) {
        PackResources pack = new PackResources() {
            private final PackLocationInfo info = new PackLocationInfo("test-pack", Component.literal("test-pack"), PackSource.BUILT_IN, Optional.empty());

            @Override
            public IoSupplier<InputStream> getRootResource(String... paths) {
                return null;
            }

            @Override
            public IoSupplier<InputStream> getResource(PackType type, Identifier location) {
                return null;
            }

            @Override
            public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
            }

            @Override
            public Set<String> getNamespaces(PackType type) {
                return Set.of("minecraft", "mod");
            }

            @Override
            public <T> T getMetadataSection(MetadataSectionType<T> serializer) {
                return null;
            }

            @Override
            public PackLocationInfo location() {
                return info;
            }

            @Override
            public void close() {
            }
        };
        return new ResourceManager() {
            @Override
            public Set<String> getNamespaces() {
                return Set.of("minecraft", "mod");
            }

            @Override
            public Optional<Resource> getResource(Identifier location) {
                String content = files.get(location);
                if (content == null) {
                    return Optional.empty();
                }
                return Optional.of(new Resource(pack, () -> new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8))));
            }

            @Override
            public List<Resource> getResourceStack(Identifier location) {
                return getResource(location).map(List::of).orElse(List.of());
            }

            @Override
            public Map<Identifier, Resource> listResources(String path, Selector filter) {
                Map<Identifier, Resource> result = new TreeMap<>();
                String prefix = path.isEmpty() ? "" : path + "/";
                for (Map.Entry<Identifier, String> entry : files.entrySet()) {
                    if (entry.getKey().getPath().startsWith(prefix) && filter.isIncluded(entry.getKey())) {
                        result.put(entry.getKey(), getResource(entry.getKey()).orElseThrow());
                    }
                }
                return result;
            }

            @Override
            public Map<Identifier, List<Resource>> listResourceStacks(String path, Selector filter) {
                Map<Identifier, List<Resource>> result = new TreeMap<>();
                for (Map.Entry<Identifier, Resource> entry : listResources(path, filter).entrySet()) {
                    result.put(entry.getKey(), List.of(entry.getValue()));
                }
                return result;
            }

            @Override
            public Stream<PackResources> listPacks() {
                return Stream.empty();
            }
        };
    }
}
