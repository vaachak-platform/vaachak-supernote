/* Study adaptation; upstream interface retained. See LICENSE. */
package dev.jraghavan.inkread
import android.app.Activity
import android.widget.Toast
class ExportController(private val host: Host) {
    interface Host {
        val activity: Activity
        val docHandle: Long
        val currentDocPath: String?
        fun engineExecute(block: () -> Unit)
    }
    fun showExportDialog() {
        Toast.makeText(host.activity, "Public export is deferred; annotations remain local", Toast.LENGTH_LONG).show()
    }
}
