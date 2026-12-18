/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Generated corpus, actual admission/crypto implementation, and repeatable host timings. */
public final class StudyQualificationSmoke {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("D07 corpus or round-trip regression");
    }
    private static byte[] epub() throws IOException {
        String[] names = {"mimetype", "META-INF/container.xml", "OPS/book.opf", "OPS/chapter.xhtml"};
        String[] values = {"application/epub+zip",
            "<container version='1.0' xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='OPS/book.opf' media-type='application/oebps-package+xml'/></rootfiles></container>",
            "<package xmlns='http://www.idpf.org/2007/opf' version='2.0' unique-identifier='id'><metadata xmlns:dc='http://purl.org/dc/elements/1.1/'><dc:identifier id='id'>synthetic</dc:identifier><dc:title>Corpus</dc:title><dc:language>en</dc:language></metadata><manifest><item id='chapter' href='chapter.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='chapter'/></spine></package>",
            "<html xmlns='http://www.w3.org/1999/xhtml'><body><p>Generated corpus text.</p></body></html>"};
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(raw)) {
            for (int i = 0; i < names.length; i++) {
                zip.putNextEntry(new ZipEntry(names[i]));
                zip.write(values[i].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return raw.toByteArray();
    }
    private static byte[] damageCentralDirectory(byte[] original, int offset) {
        byte[] changed = original.clone();
        ByteBuffer b = ByteBuffer.wrap(changed).order(ByteOrder.LITTLE_ENDIAN);
        // The end-of-central-directory record has no comment in this generated ZIP.
        int end = changed.length - 22;
        require(b.getInt(end) == 0x06054b50);
        int central = b.getInt(end + 16);
        require(b.getInt(central) == 0x02014b50);
        b.putInt(central + offset, b.getInt(central + offset) ^ 1);
        return changed;
    }
    private static void reject(File books, byte[] bytes) throws IOException {
        try {
            StudyFiles.admit(books, new ByteArrayInputStream(bytes));
            throw new AssertionError("Invalid corpus file admitted");
        } catch (IOException expected) { /* original edition must remain unchanged */ }
    }
    private static void timing(String operation, int sample, long start, long bytes) {
        System.out.printf(Locale.ROOT, "TIMING,%s,%d,%.3f,%d%n", operation, sample,
            (System.nanoTime() - start) / 1_000_000.0, bytes);
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("study-d07-");
        char[] pass = UUID.randomUUID().toString().toCharArray();
        try {
            Path source = root.resolve("source");
            File books = Files.createDirectories(source.resolve("files/books")).toFile();
            byte[] publication = epub();
            File admitted = StudyFiles.admit(books, new ByteArrayInputStream(publication));
            StudyFiles.verifyEdition(admitted);
            // CRC and declared size in the central header are not authenticated by ZIP itself.
            reject(books, damageCentralDirectory(publication, 16));
            reject(books, damageCentralDirectory(publication, 24));
            require(Arrays.equals(publication, Files.readAllBytes(admitted.toPath())));
            require(books.listFiles().length == 1);
            System.out.println("PASS: EPUB actual length/CRC checks and original preservation");
            // Benchmark the real notebook/import and archive paths, not a simulation. No user data.
            byte[] payload = new byte[4 * 1024 * 1024];
            new Random(7).nextBytes(payload);
            Path sidecar = source.resolve("files/books/fixture.inkread/annotations/page-1.inkbin");
            Files.createDirectories(sidecar.getParent());
            Files.write(sidecar, payload);
            System.out.println("TIMING,operation,sample,elapsed_ms,bytes");
            for (int i = 0; i < 5; i++) {
                long start = System.nanoTime();
                byte[] pdf = StudyFiles.notebookPdf(100);
                timing("notebook_100_pages", i, start, pdf.length);
                start = System.nanoTime();
                File book = StudyFiles.admit(books, new ByteArrayInputStream(pdf));
                timing("immutable_pdf_admission", i, start, pdf.length);
                StudyFiles.verifyEdition(book);
                Path archive = root.resolve("archive-" + i + ".vwa");
                start = System.nanoTime();
                WorkspaceArchive.pack(source, archive, pass);
                timing("archive_pack", i, start, Files.size(archive));
                Path destination = root.resolve("restore-" + i);
                start = System.nanoTime();
                WorkspaceArchive.unpack(archive, destination, pass);
                timing("archive_unpack", i, start, Files.size(archive));
                require(Arrays.equals(payload, Files.readAllBytes(destination.resolve(source.relativize(sidecar)))));
                require(Arrays.equals(publication, Files.readAllBytes(destination.resolve("files/books/" + admitted.getName()))));
            }
            System.out.println("PASS: five host benchmark iterations, verified recovered bytes");
        } finally {
            Arrays.fill(pass, '\0');
            try (var walk = Files.walk(root)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
}
