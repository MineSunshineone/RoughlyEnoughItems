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

package me.shedaniel.rei.mixin.fabric;

import me.shedaniel.rei.api.client.config.ConfigObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

@Mixin(EffectsInInventory.class)
public abstract class MixinEffectsInInventory {
    @Shadow
    @Final
    private AbstractContainerScreen<?> screen;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    protected abstract void extractEffects(GuiGraphicsExtractor graphics, Collection<MobEffectInstance> effects, int x0, int yStep, int mouseX, int mouseY, int maxWidth);

    @Inject(method = "canSeeEffects", at = @At("HEAD"), cancellable = true)
    private void rei$canSeeEffectsLeft(CallbackInfoReturnable<Boolean> cir) {
        if (ConfigObject.getInstance().isLeftSideMobEffects()) {
            cir.setReturnValue(this.screen.leftPos >= 36);
        }
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void rei$extractRenderStateLeft(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (!ConfigObject.getInstance().isLeftSideMobEffects()) return;
        ci.cancel();

        if (this.minecraft.player == null) return;
        Collection<MobEffectInstance> effects = this.minecraft.player.getActiveEffects();
        int left = this.screen.leftPos;
        if (effects.isEmpty() || left < 36) {
            return;
        }

        boolean wide = left >= 120;
        int maxWidth = wide ? 120 : 32;
        int x0 = wide ? left - 120 - 4 : left - 32 - 4;
        int yStep = 33;
        if (effects.size() > 5) {
            yStep = 132 / (effects.size() - 1);
        }
        this.extractEffects(graphics, effects, x0, yStep, mouseX, mouseY, maxWidth);
    }
}
