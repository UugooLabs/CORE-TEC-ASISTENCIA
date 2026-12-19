package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Avance WTG", appName)
  }

  @Test
  fun `stamp correlative corner badge preserves dimensions`() {
    val src = android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888)
    src.eraseColor(android.graphics.Color.LTGRAY)
    val stamped = com.example.export.ExpensePhotoHelper.stampCorrelativeCornerBadge(src, 12)
    assertEquals(400, stamped.width)
    assertEquals(300, stamped.height)
    assertEquals(false, stamped.isRecycled)
  }
}
