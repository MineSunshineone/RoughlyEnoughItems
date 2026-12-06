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

package me.shedaniel.rei.impl.common.util;

import me.shedaniel.math.Rectangle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public class RectangleUtils {
    public static Rectangle inset(Rectangle rectangle, int inset) {
        return inset(rectangle, inset, inset);
    }
    
    public static Rectangle inset(Rectangle rectangle, int insetX, int insetY) {
        return inset(rectangle, insetX, insetY, insetX, insetY);
    }
    
    public static Rectangle inset(Rectangle rectangle, int insetLeft, int insetTop, int insetRight, int insetBottom) {
        return new Rectangle(rectangle.x + insetLeft, rectangle.y + insetTop, rectangle.width - insetLeft - insetRight, rectangle.height - insetTop - insetBottom);
    }
    
    public static Rectangle excludeZones(Rectangle rectangle, Stream<Rectangle> exclusionZones) {
        List<Rectangle> intersecting = new ArrayList<>();
        exclusionZones.forEach(rect -> {
            if (rect != null && rect.intersects(rectangle)) {
                intersecting.add(rect);
            }
        });
        if (intersecting.isEmpty()) {
            return rectangle;
        }
        if (intersecting.size() > 1) {
            intersecting.sort(Comparator.comparingInt(rect -> rect.width * rect.height));
        }
        int x = rectangle.x;
        int y = rectangle.y;
        int w = rectangle.width;
        int h = rectangle.height;
        for (int i = 0, size = intersecting.size(); i < size; i++) {
            Rectangle rect2 = intersecting.get(i);
            int maxX = x + w;
            int maxY = y + h;
            int cutLeft = rect2.getMaxX() - x;
            int cutRight = maxX - rect2.x;
            int cutTop = rect2.getMaxY() - y;
            int cutBottom = maxY - rect2.y;
            
            int bestArea = 0;
            int bestX = 0, bestY = 0, bestW = 0, bestH = 0;
            
            int w1 = w - cutLeft;
            if (w1 > 0 && h > 0) {
                int area = w1 * h;
                if (area > bestArea) {
                    bestArea = area;
                    bestX = x + cutLeft;
                    bestY = y;
                    bestW = w1;
                    bestH = h;
                }
            }
            int w2 = w - cutRight;
            if (w2 > 0 && h > 0) {
                int area = w2 * h;
                if (area > bestArea) {
                    bestArea = area;
                    bestX = x;
                    bestY = y;
                    bestW = w2;
                    bestH = h;
                }
            }
            int h3 = h - cutTop;
            if (w > 0 && h3 > 0) {
                int area = w * h3;
                if (area > bestArea) {
                    bestArea = area;
                    bestX = x;
                    bestY = y + cutTop;
                    bestW = w;
                    bestH = h3;
                }
            }
            int h4 = h - cutBottom;
            if (w > 0 && h4 > 0) {
                int area = w * h4;
                if (area > bestArea) {
                    bestArea = area;
                    bestX = x;
                    bestY = y;
                    bestW = w;
                    bestH = h4;
                }
            }
            
            x = bestX;
            y = bestY;
            w = bestW;
            h = bestH;
        }
        return new Rectangle(x, y, w, h);
    }
}
