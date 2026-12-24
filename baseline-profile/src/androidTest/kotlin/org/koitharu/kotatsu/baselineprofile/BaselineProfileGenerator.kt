package org.koitharu.kotatsu.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test

class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect {
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg("kuroha.xrnix.app")), 5000)
        // library scroll
        val recycler = device.findObject(By.res("recycler")) ?: device.findObject(By.clazz("androidx.recyclerview.widget.RecyclerView"))
        recycler?.let {
            it.swipeUp(3)
            device.waitForIdle()
            it.swipeDown(3)
            device.waitForIdle()
        }
        // open first manga if present
        val first = device.findObject(By.clazz("android.widget.ImageView"))
        first?.click()
        device.waitForIdle(2000)
        // page through reader
        repeat(3) {
            device.click(device.displayWidth / 2, device.displayHeight / 2)
            device.waitForIdle(500)
        }

        // source search journey (defensive: skips if no input field or no results)
        try {
            val searchBar = device.findObject(By.res("search_bar"))
            searchBar?.click()
            device.waitForIdle(1000)

            val input = device.findObject(By.clazz("android.widget.EditText"))
                ?: device.findObject(By.clazz("androidx.appcompat.widget.AppCompatEditText"))
            input?.let {
                it.setText("manga")
                device.waitForIdle(2000)
            }

            device.pressBack()
        } catch (e: Exception) {
            // Search journey skipped: no stable input selector or no results available.
        }
    }
}
