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
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import me.shedaniel.clothconfig2.ClothConfigInitializer;
import me.shedaniel.clothconfig2.api.scroll.ScrollingContainer;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.impl.client.gui.widget.EntryRendererManager;
import me.shedaniel.rei.impl.client.gui.widget.EntryWidget;
import me.shedaniel.rei.impl.common.entry.type.collapsed.CollapsedStack;
import net.minecraft.client.Minecraft;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public class ScrolledEntryListWidget extends CollapsingEntryListWidget {
    private List</*EntryStack<?> | EntryIngredient*/ Object> stacks = new ArrayList<>();
    protected final List<EntryListStackEntry> slotPool = new ArrayList<>();
    protected final List<EntryListStackEntry> visibleEntries = new ArrayList<>();
    private final CollapsedEntriesBorderRenderer borderRenderer = new CollapsedEntriesBorderRenderer();
    private final Object2IntMap<CollapsedStack> collapsedStackIndices = new Object2IntOpenHashMap<>();
    private int poolEntrySize = -1;
    private boolean poolZoomed = false;
    protected int blockedCount;
    protected final ScrollingContainer scrolling = new ScrollingContainer() {
        @Override
        public Rectangle getBounds() {
            return ScrolledEntryListWidget.this.getBounds();
        }
        
        @Override
        public int getMaxScrollHeight() {
            return Mth.ceil((stacks.size() + blockedCount) / (innerBounds.width / (float) entrySize())) * entrySize();
        }
    };
    
    @Override
    protected void renderEntries(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.enableScissor(bounds.x, bounds.y, bounds.getMaxX(), bounds.getMaxY());
        try {
            int entrySize = entrySize();
            int width = Math.max(1, innerBounds.width / entrySize);
            int scrollAmountInt = scrolling.scrollAmountInt();
            int skip = Math.max(0, Mth.floor(scrolling.scrollAmount() / (float) entrySize));
            int nextIndex = skip * width;
            this.blockedCount = 0;
            this.visibleEntries.clear();
            Int2ObjectMap<CollapsedStack> indexedCollapsedStack = getCollapsedStackIndexed();
            int collapsedStacksIndex = 0;
            if (!collapsedStackIndices.isEmpty()) collapsedStackIndices.clear();
            collapsedStackIndices.defaultReturnValue(-1);
            
            int poolSize = slotPool.size();
            if (poolSize > 0) {
                int i = nextIndex;
                int maxY = this.bounds.getMaxY();
                for (int cont = nextIndex, visited = 0; visited < poolSize; cont++, visited++) {
                    int col = cont % width;
                    int row = cont / width;
                    int cellX = col * entrySize + innerBounds.x;
                    int cellBaseY = row * entrySize + innerBounds.y;
                    
                    EntryListStackEntry entry = slotPool.get(cont % poolSize);
                    Rectangle entryBounds = entry.getBounds();
                    boolean reassigned = entry.assignedCell != cont;
                    if (reassigned) {
                        entry.assignedCell = cont;
                        entry.backupY = cellBaseY;
                        entry.resetForPoolReuse();
                        entryBounds.setBounds(cellX, cellBaseY - scrollAmountInt, entrySize, entrySize);
                    } else {
                        entry.backupY = cellBaseY;
                        entryBounds.x = cellX - entryBounds.width / 2 + entrySize / 2;
                        entryBounds.y = cellBaseY - scrollAmountInt - entryBounds.height / 2 + entrySize / 2;
                    }
                    
                    if (entryBounds.y > maxY) break;
                    if (stacks.size() <= i) break;
                    if (notSteppingOnExclusionZones(cellX, cellBaseY - scrollAmountInt, entrySize, entrySize)) {
                        /*EntryStack<?> | List<EntryStack<?>>*/
                        Object stack = stacks.get(i++);
                        
                        if (stack instanceof EntryStack<?> entryStack) {
                            if (!entryStack.isEmpty()) {
                                entry.setSingleEntry(entryStack);
                                visibleEntries.add(entry);
                            } else {
                                entry.clearStacks();
                            }
                        } else {
                            List<EntryStack<?>> ingredient = (List<EntryStack<?>>) stack;
                            if (!ingredient.isEmpty()) {
                                entry.setEntriesList(ingredient);
                                visibleEntries.add(entry);
                            } else {
                                entry.clearStacks();
                            }
                        }
                        
                        CollapsedStack collapsedStack = indexedCollapsedStack.get(i - 1);
                        if (collapsedStack != null && collapsedStack.getIngredient().size() > 1) {
                            entry.collapsed(collapsedStack);
                            if (!collapsedStackIndices.containsKey(collapsedStack)) {
                                collapsedStackIndices.put(collapsedStack, collapsedStacksIndex++);
                            }
                        } else {
                            entry.collapsed(null);
                        }
                    } else {
                        blockedCount++;
                    }
                }
            }
            
            EntryRendererManager.renderEntries(debugger.debugTime, debugger.size, debugger.time, graphics, mouseX, mouseY, delta, visibleEntries);
            
            borderRenderer.render(graphics, visibleEntries, collapsedStackIndices);
            
            scrolling.updatePosition(delta);
        } finally {
            graphics.disableScissor();
        }
        if (scrolling.getMaxScroll() > 0) {
            scrolling.renderScrollBar(graphics, 0, REIRuntime.getInstance().isDarkThemeEnabled() ? 0.8f : 1f);
        }
    }
    
    @Override
    protected void updateEntries(int entrySize, boolean zoomed) {
        int width = Math.max(1, innerBounds.width / entrySize);
        int span = Math.max(bounds.height, bounds.getMaxY() - innerBounds.y);
        int poolRows = Math.max(1, Mth.ceil(span / (float) entrySize) + 3);
        int targetPoolSize = width * poolRows;
        
        if (poolEntrySize != entrySize || poolZoomed != zoomed) {
            slotPool.clear();
            poolEntrySize = entrySize;
            poolZoomed = zoomed;
        }
        
        if (slotPool.size() > targetPoolSize) {
            slotPool.subList(targetPoolSize, slotPool.size()).clear();
        }
        while (slotPool.size() < targetPoolSize) {
            slotPool.add((EntryListStackEntry) new EntryListStackEntry(this, innerBounds.x, innerBounds.y, entrySize, zoomed).noBackground());
        }
        for (int i = 0; i < slotPool.size(); i++) {
            EntryListStackEntry entry = slotPool.get(i);
            entry.assignedCell = -1;
            entry.resetForPoolReuse();
        }
        visibleEntries.clear();
    }
    
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amountX, double amountY) {
        if (containsChecked(mouseX, mouseY, false) && !Minecraft.getInstance().hasControlDown() && amountY != 0) {
            scrolling.offset(ClothConfigInitializer.getScrollStep() * -amountY, true);
            return true;
        }
        
        return super.mouseScrolled(mouseX, mouseY, amountX, amountY);
    }
    
    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (hasSpace() && scrolling.mouseDragged(event.x(), event.y(), event.button(), dx, dy))
            return true;
        return super.mouseDragged(event, dx, dy);
    }
    
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!hasSpace()) return false;
        if (scrolling.updateDraggingState(event.x(), event.y(), event.button()))
            return true;
        return super.mouseClicked(event, doubleClick);
    }
    
    @Override
    public List</*EntryStack<?> | List<EntryStack<?>>*/ Object> getStacks() {
        return stacks;
    }
    
    @Override
    public void setStacks(List</*EntryStack<?> | List<EntryStack<?>>*/ Object> stacks) {
        this.stacks = stacks;
    }
    
    @Override
    public Stream<EntryStack<?>> getEntries() {
        return visibleEntries.stream()
                .<EntryStack<?>>map(EntryWidget::getCurrentEntry)
                .filter(stack -> !stack.isEmpty());
    }
    
    @Override
    protected List<EntryListStackEntry> getEntryWidgets() {
        return visibleEntries;
    }
    
    @Override
    public void clearEntriesOnQuit() {
        super.clearEntriesOnQuit();
        this.visibleEntries.clear();
        this.collapsedStackIndices.clear();
        for (int i = 0; i < slotPool.size(); i++) {
            EntryListStackEntry entry = slotPool.get(i);
            entry.assignedCell = -1;
            entry.clearStacks();
            entry.resetForPoolReuse();
        }
    }
}
