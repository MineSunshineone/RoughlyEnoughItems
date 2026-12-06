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
import org.junit.jupiter.api.Test;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class RectangleUtilsTest {
    @Test
    void nonIntersectingZonesReturnOriginal() {
        Rectangle bounds = new Rectangle(10, 10, 100, 100);
        Rectangle result = RectangleUtils.excludeZones(bounds, Stream.of(new Rectangle(200, 200, 50, 50)));
        assertEquals(bounds, result);
    }

    @Test
    void singleZoneCutsSmallestSideLeavingLargestArea() {
        Rectangle bounds = new Rectangle(0, 0, 100, 100);
        // Zone covers left strip x=[0,20], y=[0,100] -> best remaining is x=[20,100], y=[0,100]
        Rectangle result = RectangleUtils.excludeZones(bounds, Stream.of(new Rectangle(0, 0, 20, 100)));
        assertEquals(new Rectangle(20, 0, 80, 100), result);
    }

    @Test
    void fullOverlapReturnsEmptyRectangle() {
        Rectangle bounds = new Rectangle(10, 10, 50, 50);
        Rectangle result = RectangleUtils.excludeZones(bounds, Stream.of(new Rectangle(0, 0, 100, 100)));
        assertEquals(new Rectangle(), result);
    }

    @Test
    void nullZonesAreIgnored() {
        Rectangle bounds = new Rectangle(0, 0, 100, 100);
        Rectangle result = RectangleUtils.excludeZones(bounds, Stream.of(null, new Rectangle(0, 0, 100, 25)));
        assertEquals(new Rectangle(0, 25, 100, 75), result);
    }
}
