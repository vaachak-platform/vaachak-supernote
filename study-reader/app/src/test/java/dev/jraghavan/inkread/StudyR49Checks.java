/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

/** Executable real production-source checks, shared by standalone Java and JUnit. */
public final class StudyR49Checks {
    private StudyR49Checks() {}
    static void exactRestore() throws Exception {
        StudyFilesR2Checks.scenario(root -> {
            byte[] original = StudyFiles.notebookPdf(71);
            byte[] wrong = StudyFiles.notebookPdf(72);
            String id = StudyFiles.hashStream(new ByteArrayInputStream(original)) + ".pdf";
            Path sidecar = Files.createDirectory(root.resolve(id + ".inkread"));
            Path ink = Files.write(sidecar.resolve("page-0000.inkbin"), new byte[]{1,2,3});
            StudyFilesR2Checks.expectFailure(() -> StudyFiles.admitExact(root.toFile(), new ByteArrayInputStream(wrong), id));
            StudyFilesR2Checks.expectFailure(() -> StudyFiles.admitExact(root.toFile(), new ByteArrayInputStream(original), "../" + id));
            StudyFilesR2Checks.expectFailure(() -> StudyFiles.admitExact(root.toFile(), new ByteArrayInputStream(original), id.replace(".pdf",".epub")));
            try (Stream<Path> entries = Files.list(root)) { StudyFilesR2Checks.check(entries.count() == 1); }
            File saved = StudyFiles.admitExact(root.toFile(), new ByteArrayInputStream(original), id);
            StudyFilesR2Checks.check(saved.getName().equals(id));
            StudyFiles.verifyEdition(saved);
            StudyFilesR2Checks.check(saved.equals(StudyFiles.admitExact(root.toFile(), new ByteArrayInputStream(original), id)));
            StudyFilesR2Checks.check(Arrays.equals(original, Files.readAllBytes(saved.toPath())));
            StudyFilesR2Checks.check(Arrays.equals(new byte[]{1,2,3}, Files.readAllBytes(ink)));
            Files.write(saved.toPath(), wrong);
            StudyFilesR2Checks.expectFailure(() -> StudyFiles.admitExact(root.toFile(), new ByteArrayInputStream(original), id));
            StudyFilesR2Checks.check(Arrays.equals(wrong, Files.readAllBytes(saved.toPath())));
        });
    }
    static void retainedAnswerIdentity() {
        Set<Integer> selected = new HashSet<>(Arrays.asList(0,2));
        StudyFilesR2Checks.check(StudyR49Rules.retainedChoices(Arrays.asList("A","B","C"), selected,
            Arrays.asList("C","B","A")).equals(selected));
        StudyFilesR2Checks.check(StudyR49Rules.retainedChoices(Arrays.asList("A","B","C"), selected,
            Arrays.asList("B","C","Changed A")).equals(Collections.singleton(1)));
        StudyFilesR2Checks.check(StudyR49Rules.retainedChoices(Arrays.asList("A","B","C"), selected,
            Arrays.asList("A","A","C")).equals(Collections.singleton(2)));
        StudyFilesR2Checks.check(StudyR49Rules.retainedChoices(Collections.emptyList(),Collections.emptySet(),
            Arrays.asList("A","B")).isEmpty());
        boolean rejected = false;
        try { StudyR49Rules.retainedChoices(Collections.singletonList("A"),Collections.singleton(1),Collections.singletonList("A")); }
        catch (IllegalArgumentException e) { rejected = true; }
        StudyFilesR2Checks.check(rejected);
    }
    public static void main(String[] args) throws Exception {
        exactRestore(); retainedAnswerIdentity();
        System.out.println("PASS: exact edition restoration including mismatch, wrong type, traversal, corrupt destination and ink preservation; reordered and ambiguous answer identities");
    }
}
