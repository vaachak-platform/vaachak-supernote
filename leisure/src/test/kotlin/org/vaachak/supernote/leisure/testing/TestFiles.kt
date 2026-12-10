package org.vaachak.supernote.leisure.testing

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.robolectric.android.controller.ContentProviderController
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Builds small, valid EPUB 3 files for tests. Nothing copyrighted; all text is synthetic. */
object TestEpub {
    fun bytes(title: String = "Test Book", author: String = "Test Author", withCover: Boolean = true, cover: ByteArray? = null): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            // EPUB requires an uncompressed "mimetype" entry first.
            val mimetype = "application/epub+zip".toByteArray()
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                compressedSize = mimetype.size.toLong()
                crc = CRC32().apply { update(mimetype) }.value
            })
            zip.write(mimetype)
            zip.closeEntry()
            fun put(name: String, data: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry()
            }
            put("META-INF/container.xml", """<?xml version="1.0"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
</container>""".toByteArray())
            val coverItem = if (withCover) """<item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/>""" else ""
            put("OEBPS/content.opf", """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">urn:uuid:00000000-0000-0000-0000-000000000001</dc:identifier>
    <dc:title>$title</dc:title>
    <dc:creator>$author</dc:creator>
    <dc:language>en</dc:language>
    <meta property="dcterms:modified">2026-01-01T00:00:00Z</meta>
  </metadata>
  <manifest>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="c1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
    <item id="c2" href="chapter2.xhtml" media-type="application/xhtml+xml"/>
    $coverItem
  </manifest>
  <spine><itemref idref="c1"/><itemref idref="c2"/></spine>
</package>""".toByteArray())
            put("OEBPS/nav.xhtml", """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head>
<body><nav epub:type="toc"><ol>
  <li><a href="chapter1.xhtml">Chapter One</a><ol><li><a href="chapter1.xhtml#part">Part A</a></li></ol></li>
  <li><a href="chapter2.xhtml">Chapter Two</a></li>
</ol></nav></body></html>""".toByteArray())
            for (n in 1..2) put("OEBPS/chapter$n.xhtml", """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter $n</title></head>
<body><h1 id="part">Chapter $n</h1><p>Synthetic text for chapter $n.</p></body></html>""".toByteArray())
            if (withCover) put("OEBPS/cover.png", cover ?: png(300, 450))
        }
        return out.toByteArray()
    }

    fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.DKGRAY)
        return ByteArrayOutputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)); out.toByteArray()
        }
    }
}

/** A document provider serving one file, standing in for the system file picker's provider. */
class FixtureDocumentProvider(var source: File, var displayName: String) : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun getType(uri: Uri): String = "application/epub+zip"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
            .apply { addRow(arrayOf<Any?>(displayName, source.length())) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY = "vaachak-supernote-test-documents"
        val uri: Uri = Uri.parse("content://$AUTHORITY/document")

        fun register(context: Context, source: File, name: String): ContentProviderController<FixtureDocumentProvider> =
            ContentProviderController.of(FixtureDocumentProvider(source, name)).create(
                ProviderInfo().apply {
                    authority = AUTHORITY
                    this.name = FixtureDocumentProvider::class.java.name
                    packageName = context.packageName
                    exported = true
                    grantUriPermissions = true
                }
            )
    }
}
