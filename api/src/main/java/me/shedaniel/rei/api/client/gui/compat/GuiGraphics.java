package me.shedaniel.rei.api.client.gui.compat;

import com.mojang.blaze3d.platform.cursor.CursorType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Compatibility shim for code that still targets the pre-26.1 GuiGraphics type.
 */
public class GuiGraphics extends GuiGraphicsExtractor {
    private final @Nullable GuiGraphicsExtractor parent;

    public GuiGraphics(Minecraft minecraft, GuiRenderState renderState, int guiWidth, int guiHeight) {
        super(minecraft, renderState, guiWidth, guiHeight);
        this.parent = null;
    }

    public GuiGraphics(GuiGraphicsExtractor extractor) {
        super(extractor.minecraft, extractor.pose(), extractor.guiRenderState, extractor.mouseX, extractor.mouseY);
        this.parent = extractor;
        this.scissorStack = extractor.scissorStack;
    }

    /**
     * Returns {@code graphics} as a {@link GuiGraphics} if it already is one, otherwise wraps it in a
     * new compatibility instance. Used at Minecraft boundaries that hand us a {@link GuiGraphicsExtractor}.
     */
    public static GuiGraphics of(GuiGraphicsExtractor graphics) {
        return graphics instanceof GuiGraphics existing ? existing : new GuiGraphics(graphics);
    }

    @Override
    public void requestCursor(CursorType cursor) {
        if (this.parent != null) {
            this.parent.requestCursor(cursor);
            return;
        }
        super.requestCursor(cursor);
    }

    @Override
    public void setPreeditOverlay(@Nullable Renderable preeditOverlay) {
        if (this.parent != null) {
            this.parent.setPreeditOverlay(preeditOverlay);
            return;
        }
        super.setPreeditOverlay(preeditOverlay);
    }

    @Override
    public ActiveTextCollector textRendererForWidget(AbstractWidget widget, HoveredTextEffects hoveredTextEffects) {
        if (this.parent != null) {
            return this.parent.textRendererForWidget(widget, hoveredTextEffects);
        }
        return super.textRendererForWidget(widget, hoveredTextEffects);
    }

    @Override
    public ActiveTextCollector textRenderer(HoveredTextEffects hoveredTextEffects, @Nullable Consumer<Style> additionalConsumer) {
        if (this.parent != null) {
            return this.parent.textRenderer(hoveredTextEffects, additionalConsumer);
        }
        return super.textRenderer(hoveredTextEffects, additionalConsumer);
    }

    @Override
    public void setTooltipForNextFrame(Font font, ItemStack stack, int x, int y) {
        if (this.parent != null) {
            this.parent.setTooltipForNextFrame(font, stack, x, y);
            return;
        }
        super.setTooltipForNextFrame(font, stack, x, y);
    }

    @Override
    public void setTooltipForNextFrame(Font font, List<Component> components, Optional<TooltipComponent> tooltipImage, int x, int y, @Nullable Identifier background, boolean replace) {
        if (this.parent != null) {
            this.parent.setTooltipForNextFrame(font, components, tooltipImage, x, y, background, replace);
            return;
        }
        super.setTooltipForNextFrame(font, components, tooltipImage, x, y, background, replace);
    }

    @Override
    public void setTooltipForNextFrame(Font font, List<FormattedCharSequence> lines, Optional<TooltipComponent> tooltipImage, ClientTooltipPositioner positioner, int x, int y, boolean focused, @Nullable Identifier background) {
        if (this.parent != null) {
            this.parent.setTooltipForNextFrame(font, lines, tooltipImage, positioner, x, y, focused, background);
            return;
        }
        super.setTooltipForNextFrame(font, lines, tooltipImage, positioner, x, y, focused, background);
    }

    @Override
    public void setComponentTooltipForNextFrame(Font font, List<Component> components, int x, int y, @Nullable Identifier background) {
        if (this.parent != null) {
            this.parent.setComponentTooltipForNextFrame(font, components, x, y, background);
            return;
        }
        super.setComponentTooltipForNextFrame(font, components, x, y, background);
    }

    @Override
    public void setTooltipForNextFrame(Font font, List<? extends FormattedCharSequence> lines, int x, int y, @Nullable Identifier background) {
        if (this.parent != null) {
            this.parent.setTooltipForNextFrame(font, lines, x, y, background);
            return;
        }
        super.setTooltipForNextFrame(font, lines, x, y, background);
    }

    @Override
    public void setTooltipForNextFrame(Font font, List<FormattedCharSequence> lines, ClientTooltipPositioner positioner, int x, int y, boolean focused) {
        if (this.parent != null) {
            this.parent.setTooltipForNextFrame(font, lines, positioner, x, y, focused);
            return;
        }
        super.setTooltipForNextFrame(font, lines, positioner, x, y, focused);
    }

    @Override
    public void extractDeferredElements(int mouseX, int mouseY, float partialTick) {
        if (this.parent != null) {
            this.parent.extractDeferredElements(mouseX, mouseY, partialTick);
            return;
        }
        super.extractDeferredElements(mouseX, mouseY, partialTick);
    }

    public void drawString(Font font, FormattedCharSequence text, int x, int y, int color) {
        text(font, text, x, y, color);
    }

    public void drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        text(font, text, x, y, color, shadow);
    }

    public void drawString(Font font, Component text, int x, int y, int color) {
        text(font, text, x, y, color);
    }

    public void drawString(Font font, Component text, int x, int y, int color, boolean shadow) {
        text(font, text, x, y, color, shadow);
    }

    public void drawString(Font font, String text, int x, int y, int color) {
        text(font, text, x, y, color);
    }

    public void drawString(Font font, String text, int x, int y, int color, boolean shadow) {
        text(font, text, x, y, color, shadow);
    }

    public void drawCenteredString(Font font, String text, int x, int y, int color) {
        centeredText(font, text, x, y, color);
    }

    public void drawCenteredString(Font font, Component text, int x, int y, int color) {
        centeredText(font, text, x, y, color);
    }

    public void drawWordWrap(Font font, Component text, int x, int y, int width, int color) {
        textWithWordWrap(font, text, x, y, width, color);
    }

    public void renderDeferredElements() {
        extractDeferredElements(this.mouseX, this.mouseY, 0.0F);
    }

    public void renderOutline(int x, int y, int width, int height, int color) {
        outline(x, y, width, height, color);
    }

    public void hLine(int minX, int maxX, int y, int color) {
        horizontalLine(minX, maxX, y, color);
    }

    public void vLine(int x, int minY, int maxY, int color) {
        verticalLine(x, minY, maxY, color);
    }

    public void renderItem(ItemStack stack, int x, int y) {
        item(stack, x, y);
    }

    public void renderItem(ItemStack stack, int x, int y, int seed) {
        item(stack, x, y, seed);
    }

    public void renderItemDecorations(Font font, ItemStack stack, int x, int y) {
        itemDecorations(font, stack, x, y);
    }

    public void renderItemDecorations(Font font, ItemStack stack, int x, int y, String text) {
        itemDecorations(font, stack, x, y, text);
    }

    public void withFreshScissorStack(Runnable runnable) {
        GuiGraphicsExtractor.ScissorStack previous = this.scissorStack;
        try {
            GuiGraphicsExtractor.ScissorStack fresh = new GuiGraphicsExtractor.ScissorStack(new ScreenRectangle(0, 0, this.guiWidth(), this.guiHeight()));
            this.scissorStack = fresh;
            if (this.parent != null) {
                this.parent.scissorStack = fresh;
            }
            runnable.run();
        } finally {
            this.scissorStack = previous;
            if (this.parent != null) {
                this.parent.scissorStack = previous;
            }
        }
    }
}
