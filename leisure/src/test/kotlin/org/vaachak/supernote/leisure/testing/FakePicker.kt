package org.vaachak.supernote.leisure.testing

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Stands in for the system document picker: every launch immediately returns [result]. */
class FakePicker(var result: Any?) {
    var launches = 0
        private set

    private val registry = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
        ) {
            launches++
            dispatchResult(requestCode, result)
        }
    }

    private val owner = object : ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry = registry
    }

    @Composable
    fun Provide(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner, content = content)
    }
}

/** A two-page CBZ of plain PNGs. */
object TestComic {
    fun cbz(): ByteArray {
        val image = TestEpub.png(PAGE_WIDTH, PAGE_HEIGHT)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (name in listOf("page01.png", "page02.png")) {
                zip.putNextEntry(ZipEntry(name)); zip.write(image); zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private const val PAGE_WIDTH = 120
    private const val PAGE_HEIGHT = 180
}

