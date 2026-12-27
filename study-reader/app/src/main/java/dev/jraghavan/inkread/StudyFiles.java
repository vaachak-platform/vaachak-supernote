/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.*;

/** Immutable private editions. Never overwrites an existing publication or its ink sidecar. */
public final class StudyFiles {
    private StudyFiles() {}
    public static final long MAX_BYTES = 128L * 1024 * 1024;
    private static final long MAX_EXPANDED = 256L * 1024 * 1024;
    private static final long MAX_ENTRY = 32L * 1024 * 1024;
    private static final byte[] EPUB = "application/epub+zip".getBytes(StandardCharsets.US_ASCII);

    public static synchronized File admit(File directory, InputStream source) throws IOException {
        return admitInternal(directory, source, null);
    }

    /** Restore only the exact missing edition; reject another edition before publication. */
    public static synchronized File admitExact(File directory, InputStream source, String edition) throws IOException {
        if (!isPublicationIdentity(edition)) throw new IOException("Invalid expected publication identity");
        return admitInternal(directory, source, edition);
    }

    public static boolean isPublicationIdentity(String edition) {
        return edition != null && edition.matches("[0-9a-f]{64}\\.(pdf|epub)");
    }

    private static File admitInternal(File directory, InputStream source, String expected) throws IOException {
        Path root = privateDirectory(directory);
        Path temporary = Files.createTempFile(root, ".incoming-", ".part");
        try {
            MessageDigest digest = sha256();
            long total = 0;
            try (FileOutputStream output = new FileOutputStream(temporary.toFile())) {
                byte[] buffer = new byte[65536];
                int count;
                while ((count = source.read(buffer)) != -1) {
                    if (count == 0) throw new IOException("Input made no progress");
                    total += count;
                    if (total > MAX_BYTES) throw new IOException("Document exceeds 128 MiB");
                    output.write(buffer, 0, count);
                    digest.update(buffer, 0, count);
                }
                output.getFD().sync();
            }
            String extension = type(temporary.toFile());
            String id = hex(digest.digest());
            String identity = id + extension;
            if (expected != null && !expected.equals(identity))
                throw new IOException("Selected content is not the original edition");
            Path destination = root.resolve(identity);
            if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
                verifyEdition(destination.toFile());
            } else {
                // Private same-filesystem temporary file; single process serializes all admissions.
                Files.move(temporary, destination);
            }
            return destination.toFile();
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    // The workspace owns this directory. Reject an existing leaf link rather than following it.
    // This does not claim protection from hostile concurrent changes to parent directories.
    private static Path privateDirectory(File directory) throws IOException {
        Path root = directory.toPath();
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) Files.createDirectories(root);
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Private publication directory required");
        return root;
    }

    /** Validate an existing immutable edition without importing, renaming or opening a sidecar. */
    public static void verifyEdition(File file) throws IOException {
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) || file.length() < 5 || file.length() > MAX_BYTES)
            throw new IOException("Invalid publication size or file type");
        if (!file.getName().equals(hash(file) + type(file))) throw new IOException("Publication identity mismatch");
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private static String hash(File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            return hashStream(in);
        }
    }

    /** Hash an already-open publication stream with the same immutable admission budget. */
    static String hashStream(InputStream in) throws IOException {
        MessageDigest digest = sha256();
        byte[] buffer = new byte[65536]; int count; long total = 0;
        while ((count = in.read(buffer)) != -1) {
            if (count <= 0 || count > buffer.length || (total += count) > MAX_BYTES)
                throw new IOException("Invalid publication stream length");
            digest.update(buffer, 0, count);
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) result.append(Character.forDigit((b >>> 4) & 15, 16))
                                  .append(Character.forDigit(b & 15, 16));
        return result.toString();
    }

    private static String type(File file) throws IOException {
        byte[] head = new byte[5];
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) { in.readFully(head); }
        if (Arrays.equals(head, "%PDF-".getBytes(StandardCharsets.US_ASCII))) return ".pdf";
        if (head[0] == 0x50 && head[1] == 0x4b && head[2] == 3 && head[3] == 4) {
            checkEpub(file);
            return ".epub";
        }
        throw new IOException("Only PDF and EPUB publications are supported");
    }

    /** Admission envelope, not a replacement for parser/decoder security checks. */
    private static void checkEpub(File file) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.size() > 4096) throw new IOException("Too many EPUB resources");
            Set<String> seen = new HashSet<>();
            long expanded = 0;
            long actualExpanded = 0;
            byte[] buffer = new byte[65536];
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.isEmpty() || name.length() > 512 || name.startsWith("/") || name.contains("\\") ||
                    name.contains(":") || Arrays.asList(name.split("/", -1)).contains("..") || !seen.add(name)) {
                    throw new IOException("Unsafe EPUB resource name");
                }
                long size = entry.getSize();
                if (size < 0 || size > MAX_ENTRY || expanded > MAX_EXPANDED - size) {
                    throw new IOException("EPUB expansion budget exceeded");
                }
                expanded += size;
                // Central-directory sizes are untrusted. Bound actual decompression, validate
                // each resource's length and CRC without extracting any path to the filesystem.
                long actual = 0;
                CRC32 crc = new CRC32();
                try (InputStream in = zip.getInputStream(entry)) {
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (count == 0 || actual > size - count ||
                            actualExpanded > MAX_EXPANDED - count) {
                            throw new IOException("EPUB actual expansion budget exceeded");
                        }
                        actual += count;
                        actualExpanded += count;
                        crc.update(buffer, 0, count);
                    }
                }
                if (actual != size || crc.getValue() != entry.getCrc()) {
                    throw new IOException("EPUB resource length or checksum mismatch");
                }
            }
            ZipEntry mime = zip.getEntry("mimetype");
            ZipEntry container = zip.getEntry("META-INF/container.xml");
            if (mime == null || mime.getSize() != EPUB.length || container == null || container.isDirectory()) {
                throw new IOException("Missing EPUB container metadata");
            }
            try (DataInputStream in = new DataInputStream(zip.getInputStream(mime))) {
                byte[] actual = new byte[EPUB.length]; in.readFully(actual);
                if (!Arrays.equals(actual, EPUB) || in.read() != -1) throw new IOException("Invalid EPUB mimetype");
            }
        }
    }

    /** A fixed-page notebook using a fresh identity; PDFium renders it, native ink remains editable. */
    public static File createNotebook(File directory, int pages) throws IOException {
        Path root = privateDirectory(directory);
        Path destination = root.resolve("notebook-" + UUID.randomUUID() + ".pdf");
        Path temporary = Files.createTempFile(root, ".notebook-", ".part");
        try {
            byte[] pdf = notebookPdf(pages);
            try (FileOutputStream out = new FileOutputStream(temporary.toFile())) {
                out.write(pdf); out.getFD().sync();
            }
            Files.move(temporary, destination);
            return destination.toFile();
        } finally { Files.deleteIfExists(temporary); }
    }

    public static byte[] notebookPdf(int pages) throws IOException {
        if (pages < 1 || pages > 100) throw new IllegalArgumentException("Notebook page count must be 1–100");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        write(out, "%PDF-1.4\n");
        object(out, offsets, "<< /Type /Catalog /Pages 2 0 R >>");
        StringBuilder kids = new StringBuilder();
        for (int i=0; i<pages; i++) kids.append(i+4).append(" 0 R ");
        object(out, offsets, "<< /Type /Pages /Count " + pages + " /Kids [" + kids + "] >>");
        object(out, offsets, "<< /Length 0 >>\nstream\nendstream");
        for (int i=0; i<pages; i++) object(out, offsets, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 540 720] /Resources << >> /Contents 3 0 R >>");
        int xref = out.size();
        write(out, "xref\n0 " + offsets.size() + "\n0000000000 65535 f \n");
        for (int i=1; i<offsets.size(); i++) write(out, String.format(Locale.ROOT, "%010d 00000 n \n", offsets.get(i)));
        write(out, "trailer\n<< /Size " + offsets.size() + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        return out.toByteArray();
    }
    private static void object(ByteArrayOutputStream out, List<Integer> offsets, String body) throws IOException {
        int number = offsets.size(); offsets.add(out.size()); write(out, number + " 0 obj\n" + body + "\nendobj\n");
    }
    private static void write(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.US_ASCII));
    }
}
