/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Stream;

/** Same production-source regressions run by standalone host Java and by Gradle/JUnit. */
public final class StudyFilesR2Checks {
    private StudyFilesR2Checks() {}
    @FunctionalInterface interface Operation { void run() throws Exception; }
    @FunctionalInterface interface Scenario { void run(Path root) throws Exception; }
    static void expectFailure(Operation operation) throws Exception {
        try { operation.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected IOException");
    }
    static void check(boolean value) { if (!value) throw new AssertionError("Publication invariant"); }
    static void scenario(Scenario scenario) throws Exception {
        Path root = Files.createTempDirectory("study-r2-");
        try { scenario.run(root); }
        finally {
            try (Stream<Path> paths = Files.walk(root)) {
                for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator)
                    Files.delete(path);
            }
        }
    }
    static File admit(Path root, byte[] pdf) throws IOException {
        return StudyFiles.admit(root.toFile(), new ByteArrayInputStream(pdf));
    }
    public static void linkedDirectory() throws Exception {
        scenario(root -> {
            Path original = Files.createDirectory(root.resolve("original"));
            Path alias = Files.createSymbolicLink(root.resolve("alias"), original);
            byte[] pdf = StudyFiles.notebookPdf(1);
            expectFailure(() -> admit(alias, pdf));
            expectFailure(() -> StudyFiles.createNotebook(alias.toFile(), 1));
            try (Stream<Path> entries = Files.list(original)) { check(entries.count() == 0); }
            check(Files.isSymbolicLink(alias));
        });
    }
    public static void existingEditionAndInk() throws Exception {
        scenario(root -> {
            byte[] pdf = StudyFiles.notebookPdf(2);
            File saved = admit(root, pdf);
            Path ink = Files.createDirectory(root.resolve(saved.getName() + ".inkread"));
            Path page = Files.write(ink.resolve("page-0000.inkbin"), new byte[]{12, 34, 56});
            check(saved.equals(admit(root, pdf)));
            StudyFiles.verifyEdition(saved);
            check(Arrays.equals(pdf, Files.readAllBytes(saved.toPath())));
            check(Arrays.equals(new byte[]{12,34,56}, Files.readAllBytes(page)));
        });
    }
    public static void linkedEdition() throws Exception {
        scenario(root -> {
            byte[] pdf = StudyFiles.notebookPdf(1);
            Path dest = admit(root, pdf).toPath();
            Path original = Files.move(dest, root.resolve("original.pdf"));
            Files.createSymbolicLink(dest, original);
            expectFailure(() -> admit(root, pdf));
            expectFailure(() -> StudyFiles.verifyEdition(dest.toFile()));
            check(Arrays.equals(pdf, Files.readAllBytes(original)));
            check(Files.isSymbolicLink(dest));
            Files.delete(original);
            expectFailure(() -> admit(root, pdf));
            check(Files.isSymbolicLink(dest));
        });
    }
    public static void oversizedExistingEdition() throws Exception {
        scenario(root -> {
            byte[] pdf = StudyFiles.notebookPdf(1);
            File dest = admit(root, pdf);
            try (RandomAccessFile file = new RandomAccessFile(dest, "rw")) {
                file.setLength(StudyFiles.MAX_BYTES + 1);
            }
            expectFailure(() -> admit(root, pdf));
            check(dest.length() == StudyFiles.MAX_BYTES + 1);
            try (Stream<Path> entries = Files.list(root)) { check(entries.count() == 1); }
        });
    }
    public static void notebookAndRegularDirectory() throws Exception {
        scenario(root -> {
            Path books = root.resolve("books");
            File note = StudyFiles.createNotebook(books.toFile(), 2);
            check(Arrays.equals(StudyFiles.notebookPdf(2), Files.readAllBytes(note.toPath())));
            Path regular = Files.write(root.resolve("file"), new byte[]{42});
            expectFailure(() -> StudyFiles.createNotebook(regular.toFile(), 1));
            expectFailure(() -> admit(regular, StudyFiles.notebookPdf(1)));
            check(Arrays.equals(new byte[]{42}, Files.readAllBytes(regular)));
        });
    }
    public static void main(String[] args) throws Exception {
        linkedDirectory(); existingEditionAndInk(); linkedEdition(); oversizedExistingEdition();
        notebookAndRegularDirectory();
        System.out.println("PASS: 5 R2 production-source publication and ink-preservation checks");
    }
}
