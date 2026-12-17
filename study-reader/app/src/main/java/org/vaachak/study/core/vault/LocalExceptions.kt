/* SPDX-License-Identifier: AGPL-3.0-only */
package org.vaachak.study.core.vault
internal class VaultConflict : IllegalStateException("Record changed")
internal class VaultReferenceUnavailable : IllegalStateException("Record unavailable")
internal class VaultNotebookNotEmpty : IllegalStateException("Deck is not empty")
