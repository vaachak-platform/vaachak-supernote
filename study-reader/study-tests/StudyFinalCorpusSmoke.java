/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Deterministic multi-resource publication admission fixture; not a device rendering benchmark. */
public final class StudyFinalCorpusSmoke {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("D07-FINAL multi-resource corpus regression");
    }
    private static void resource(ZipOutputStream zip, String name, String value) throws Exception {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0);
        zip.putNextEntry(entry);
        zip.write(value.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
    private static byte[] publication() throws Exception {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(raw)) {
            byte[] mime = "application/epub+zip".getBytes(StandardCharsets.US_ASCII);
            CRC32 crc = new CRC32(); crc.update(mime);
            ZipEntry first = new ZipEntry("mimetype"); first.setTime(0);
            first.setMethod(ZipEntry.STORED); first.setSize(mime.length); first.setCompressedSize(mime.length); first.setCrc(crc.getValue());
            zip.putNextEntry(first); zip.write(mime); zip.closeEntry();
            resource(zip, "META-INF/container.xml", "<container version='1.0' xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='OPS/book.opf' media-type='application/oebps-package+xml'/></rootfiles></container>");
            StringBuilder manifest = new StringBuilder("<item id='css' href='style.css' media-type='text/css'/>");
            StringBuilder spine = new StringBuilder();
            for (int chapter = 0; chapter < 12; chapter++) {
                manifest.append("<item id='c").append(chapter).append("' href='chapter-").append(chapter).append(".xhtml' media-type='application/xhtml+xml'/>");
                spine.append("<itemref idref='c").append(chapter).append("'/>");
                StringBuilder html = new StringBuilder("<html xmlns='http://www.w3.org/1999/xhtml'><head><title>Study</title><link rel='stylesheet' type='text/css' href='style.css'/></head><body><h1>Chapter ").append(chapter).append("</h1>");
                for (int paragraph = 0; paragraph < 80; paragraph++) html.append("<p>Section ").append(paragraph).append(": Résumé — अध्ययन — Ελληνικά. <em>Reading and evidence</em>, with a table and a reference.</p>");
                html.append("<table><tr><td>Evidence</td><td>Review</td></tr></table></body></html>");
                resource(zip, "OPS/chapter-"+chapter+".xhtml", html.toString());
            }
            resource(zip, "OPS/style.css", "body { margin: 1em; } p { line-height: 1.4; } table { border-collapse: collapse; }");
            resource(zip, "OPS/book.opf", "<package xmlns='http://www.idpf.org/2007/opf' version='2.0' unique-identifier='id'><metadata xmlns:dc='http://purl.org/dc/elements/1.1/'><dc:identifier id='id'>study-final-corpus</dc:identifier><dc:title>Study corpus</dc:title><dc:language>en</dc:language></metadata><manifest>"+manifest+"</manifest><spine>"+spine+"</spine></package>");
        }
        return raw.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("study-final-corpus-");
        try {
            byte[] epub = publication();
            require(Arrays.equals(epub, publication()));
            File first = null;
            for (int i = 0; i < 5; i++) {
                long start = System.nanoTime();
                File file = StudyFiles.admit(root.toFile(), new ByteArrayInputStream(epub));
                long admitted = System.nanoTime();
                StudyFiles.verifyEdition(file);
                System.out.printf(Locale.ROOT, "FINAL_CORPUS,epub_12_chapters,%d,%.3f,%.3f,%d%n", i,
                    (admitted-start)/1_000_000.0,(System.nanoTime()-admitted)/1_000_000.0,epub.length);
                require(Arrays.equals(epub, Files.readAllBytes(file.toPath())));
                if (first == null) first = file; else require(first.equals(file));
            }
            require(root.toFile().listFiles().length == 1);
            System.out.println("PASS: 12-chapter multilingual EPUB, five verified immutable admissions");
        } finally {
            try (var walk = Files.walk(root)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
}
