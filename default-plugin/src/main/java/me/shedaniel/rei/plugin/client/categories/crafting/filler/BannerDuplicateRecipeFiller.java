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

package me.shedaniel.rei.plugin.client.categories.crafting.filler;

import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.plugin.common.displays.crafting.DefaultCustomShapelessDisplay;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.BannerDuplicateRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

import java.util.*;

public class BannerDuplicateRecipeFiller implements CraftingRecipeFiller<BannerDuplicateRecipe> {
    @Override
    public Collection<Display> apply(RecipeHolder<BannerDuplicateRecipe> recipe) {
        Optional<Registry<BannerPattern>> registry = BasicDisplay.registryAccess().lookup(Registries.BANNER_PATTERN);
        if (registry.isEmpty()) return Collections.emptyList();
        Holder<BannerPattern>[] allPatterns = registry.get().listElements().toArray(Holder[]::new);
        if (allPatterns.length == 0) return Collections.emptyList();
        
        BannerDuplicateRecipe duplicateRecipe = recipe.value();
        List<Display> displays = new ArrayList<>();
        DyeColor[] colors = DyeColor.values();
        Random random = new Random();
        BannerPatternLayers probePattern = new BannerPatternLayers(List.of(new BannerPatternLayers.Layer(allPatterns[0], DyeColor.WHITE)));
        
        for (DyeColor color : colors) {
            Optional<Item> bannerOptional = BuiltInRegistries.ITEM.getOptional(Identifier.parse(color.getName() + "_banner"));
            if (bannerOptional.isEmpty()) continue;
            Item bannerItem = bannerOptional.get();
            ItemStack blankBanner = new ItemStack(bannerItem);
            ItemStack probeBanner = new ItemStack(bannerItem);
            probeBanner.set(DataComponents.BANNER_PATTERNS, probePattern);
            if (!duplicateRecipe.matches(CraftingInput.of(2, 1, List.of(probeBanner, blankBanner)), null)) {
                continue;
            }
            
            EntryIngredient.Builder patternedBuilder = EntryIngredient.builder();
            for (ItemStack banner : ShieldDecorationRecipeFiller.randomizeBannersForColor(bannerItem, colors, allPatterns, random)) {
                patternedBuilder.add(EntryStacks.of(banner));
            }
            EntryIngredient inputsFirst = patternedBuilder.build();
            EntryStack<?> inputsSecond = EntryStacks.of(bannerItem);
            EntryIngredient.unifyFocuses(inputsFirst);
            displays.add(new DefaultCustomShapelessDisplay(
                    List.of(inputsFirst, EntryIngredient.of(inputsSecond)),
                    List.of(inputsFirst),
                    Optional.of(recipe.id().identifier())));
        }
        
        return displays;
    }
    
    @Override
    public Class<BannerDuplicateRecipe> getRecipeClass() {
        return BannerDuplicateRecipe.class;
    }
}
