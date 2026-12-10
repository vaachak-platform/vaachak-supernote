package org.vaachak.supernote.leisure.testing

import org.vaachak.supernote.leisure.catalog.SecretBox

/** Robolectric has no AndroidKeyStore; this stands in for it. Never use outside tests. */
class FakeSecretBox : SecretBox {
    override fun seal(plain: String): String = "sealed:" + plain.reversed()
    override fun open(sealed: String): String? = sealed.removePrefix("sealed:").takeIf { it != sealed }?.reversed()
}
