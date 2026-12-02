package com.hos.rushdpatients.testutil

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry

/** Full visible window, including dialogs, on every supported API from Android 6. */
fun captureWindowBitmap(): Bitmap = checkNotNull(
    InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
) { "Window screenshot unavailable" }
