package com.reeltrak.app.core.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.reeltrak.app.core.ui.components.TicksComponentsPreviewDark
import com.reeltrak.app.core.ui.components.TicksComponentsPreviewLight
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TicksComponentsScreenshotTest {

    @Test
    fun renderLightAndDarkPreviews() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        val outputDir = File("build/reports/ticks_previews").apply { mkdirs() }
        val artifactDir = File("C:/Users/pavan/.gemini/antigravity/brain/8602dcf5-51d6-46aa-b401-005d5f421123").apply { mkdirs() }

        // Render Light Preview
        renderComposableToPng(
            activity = activity,
            outFile = File(outputDir, "ticks_preview_light.png"),
            artifactFile = File(artifactDir, "ticks_preview_light.png")
        ) {
            TicksComponentsPreviewLight()
        }

        // Render Dark Preview
        renderComposableToPng(
            activity = activity,
            outFile = File(outputDir, "ticks_preview_dark.png"),
            artifactFile = File(artifactDir, "ticks_preview_dark.png")
        ) {
            TicksComponentsPreviewDark()
        }
    }

    private fun renderComposableToPng(
        activity: ComponentActivity,
        outFile: File,
        artifactFile: File,
        content: @androidx.compose.runtime.Composable () -> Unit
    ) {
        val composeView = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            activity.window.decorView.setViewTreeLifecycleOwner(activity)
            activity.window.decorView.setViewTreeSavedStateRegistryOwner(activity)
            setContent(content)
        }

        activity.setContentView(composeView)

        val width = 1080
        val heightMeasureSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val widthMeasureSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)

        composeView.measure(widthMeasureSpec, heightMeasureSpec)
        val measuredHeight = composeView.measuredHeight.coerceAtLeast(1800)
        composeView.layout(0, 0, width, measuredHeight)

        val bitmap = Bitmap.createBitmap(width, measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        composeView.draw(canvas)

        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        FileOutputStream(artifactFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        println("Generated preview screenshot: ${outFile.absolutePath} (size: ${outFile.length()} bytes)")
    }
}
