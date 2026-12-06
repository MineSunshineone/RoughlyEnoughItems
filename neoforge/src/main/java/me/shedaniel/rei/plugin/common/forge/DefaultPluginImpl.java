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

package me.shedaniel.rei.plugin.common.forge;

import dev.architectury.event.CompoundEventResult;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.fluid.FluidSupportProvider;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.plugin.common.DefaultPlugin;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

import java.util.ArrayList;
import java.util.List;

public class DefaultPluginImpl extends DefaultPlugin {
    @Override
    public void registerFluidSupport(FluidSupportProvider support) {
        super.registerFluidSupport(support);
        support.register(stack -> {
            ItemStack itemStack = stack.getValue();
            if (itemStack.isEmpty()) return CompoundEventResult.pass();
            ResourceHandler<FluidResource> handler = ItemAccess.forStack(itemStack).getCapability(Capabilities.Fluid.ITEM);
            if (handler != null && handler.size() > 0) {
                List<EntryStack<dev.architectury.fluid.FluidStack>> fluidStacks = new ArrayList<>();
                for (int i = 0; i < handler.size(); i++) {
                    int amount = handler.getAmountAsInt(i);
                    if (amount > 0) {
                        FluidStack neoforge = handler.getResource(i).toStack(amount);
                        if (!neoforge.isEmpty()) {
                            fluidStacks.add(EntryStacks.of(dev.architectury.fluid.FluidStack.create(neoforge.getFluid(), neoforge.getAmount(), neoforge.getComponentsPatch())));
                        }
                    }
                }
                if (!fluidStacks.isEmpty()) {
                    return CompoundEventResult.interruptTrue(fluidStacks.stream());
                }
            }
            
            return CompoundEventResult.pass();
        });
    }
}
