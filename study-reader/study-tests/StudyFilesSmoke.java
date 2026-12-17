/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

public final class StudyFilesSmoke {
    static void require(boolean value) { if (!value) throw new AssertionError(); }
    static void reject(File root, byte[] data) throws Exception {
        try { StudyFiles.admit(root, new ByteArrayInputStream(data)); throw new AssertionError("accepted invalid file"); }
        catch (IOException expected) { }
    }
    static byte[] epub(String extra) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : new String[]{"mimetype", "META-INF/container.xml", extra}) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write((name.equals("mimetype") ? "application/epub+zip" : "test").getBytes("UTF-8"));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("study-editions").toFile();
        try {
            byte[] one = StudyFiles.notebookPdf(1), two = StudyFiles.notebookPdf(2);
            File a = StudyFiles.admit(root, new ByteArrayInputStream(one));
            File b = StudyFiles.admit(root, new ByteArrayInputStream(two));
            require(!a.equals(b)); require(a.equals(StudyFiles.admit(root, new ByteArrayInputStream(one))));
            require(java.util.Arrays.equals(one, Files.readAllBytes(a.toPath())));
            require(StudyFiles.admit(root, new ByteArrayInputStream(epub("OPS/book.xhtml"))).getName().endsWith(".epub"));
            reject(root, epub("../outside")); reject(root, new byte[]{1,2,3});
            File n1 = StudyFiles.createNotebook(root, 20), n2 = StudyFiles.createNotebook(root, 20);
            require(!n1.equals(n2)); require(n1.length() > 0 && n2.length() > 0);
            try { StudyFiles.notebookPdf(101); throw new AssertionError(); } catch (IllegalArgumentException expected) { }
            Files.write(a.toPath(), new byte[]{0}); reject(root, one); require(a.length() == 1);
            require(root.listFiles((dir, name) -> name.endsWith(".part")).length == 0);
            if (args.length > 0) Files.write(Paths.get(args[0]), StudyFiles.notebookPdf(20));
            System.out.println("PASS: immutable import, distinct editions, EPUB admission, notebook identities, corrupt destination protection, temporary cleanup");
        } finally {
            File[] entries = root.listFiles(); if (entries != null) for (File file : entries) Files.delete(file.toPath());
            Files.delete(root.toPath());
        }
    }
}
