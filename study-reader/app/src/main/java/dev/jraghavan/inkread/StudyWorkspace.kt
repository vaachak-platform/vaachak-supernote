/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.content.Context
import java.io.File

/** Old installs retain all original paths. Only a validated fresh restore selects a new root. */
internal object StudyWorkspace {
    fun root(context: Context): File = WorkspaceRecovery.root(context.filesDir)
    fun prefs(context: Context, name: String) = context.getSharedPreferences(
        if (WorkspaceRecovery.restored(context.filesDir)) "restored_v1_$name" else name, Context.MODE_PRIVATE)
}
