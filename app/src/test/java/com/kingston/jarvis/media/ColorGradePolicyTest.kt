package com.kingston.jarvis.media

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorGradePolicyTest {
    @Test fun allColorControlsDefaultToNeutral() {
        assertEquals(0f, VideoEditProject().exposureEv, 0.0001f)
        assertEquals(0f, VideoEditProject().brightness, 0.0001f)
        assertEquals(0f, VideoEditProject().contrast, 0.0001f)
        assertEquals(0f, ColorGradePolicy.normalizedBrightness(0f), 0.0001f)
        assertEquals(0f, ColorGradePolicy.normalizedContrast(0f), 0.0001f)
    }

    @Test fun brightnessAndContrastClampToMedia3Range() {
        assertEquals(-1f, ColorGradePolicy.normalizedBrightness(-5f), 0.0001f)
        assertEquals(1f, ColorGradePolicy.normalizedBrightness(5f), 0.0001f)
        assertEquals(-1f, ColorGradePolicy.normalizedContrast(-2f), 0.0001f)
        assertEquals(1f, ColorGradePolicy.normalizedContrast(2f), 0.0001f)
    }

    @Test fun exposureEvIsBoundedAndMapsToStops() {
        assertEquals(-2f, ColorGradePolicy.normalizedExposureEv(-9f), 0.0001f)
        assertEquals(2f, ColorGradePolicy.normalizedExposureEv(9f), 0.0001f)
        assertEquals(0.25f, ColorGradePolicy.exposureScale(-2f), 0.0001f)
        assertEquals(1f, ColorGradePolicy.exposureScale(0f), 0.0001f)
        assertEquals(4f, ColorGradePolicy.exposureScale(2f), 0.0001f)
    }

    @Test fun nonFiniteValuesReturnNeutral() {
        assertEquals(0f, ColorGradePolicy.normalizedExposureEv(Float.NaN), 0.0001f)
        assertEquals(0f, ColorGradePolicy.normalizedExposureEv(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, ColorGradePolicy.normalizedBrightness(Float.NaN), 0.0001f)
        assertEquals(0f, ColorGradePolicy.normalizedBrightness(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, ColorGradePolicy.normalizedContrast(Float.NEGATIVE_INFINITY), 0.0001f)
    }
}
