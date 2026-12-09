package app.bitz

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.bitz.cart.ShareReceipt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The picture a shared receipt becomes: story-sized, the receipt on an orange backdrop. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class ShareReceiptTest {
    @Test fun aSharedReceiptIsAStorySizedPicture() {
        val ctx = RuntimeEnvironment.getApplication()
        // The day receipt from the screenshots stands in for a captured one (cropped to the paper).
        val shot = File("../screenshots/41-calendar-day.png")
        val receipt = if (shot.exists()) BitmapFactory.decodeFile(shot.path).let { Bitmap.createBitmap(it, 40, 40, it.width - 80, 1470) }
            else Bitmap.createBitmap(600, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFFBF4.toInt()) }
        val out = ShareReceipt.compose(ctx, receipt)
        assertEquals(1080, out.width)
        assertEquals(1920, out.height)
        assertEquals("the backdrop is opaque", 255, out.getPixel(5, 5) ushr 24)
        File("../screenshots/43-share-receipt.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
