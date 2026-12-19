/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Locale;

/** Actual immutable admissions of the checked-in fixture corpus; no rendering/device claim. */
public final class StudyAssuranceCorpusSmoke {
    private static final String[] NAMES = {"minimal.pdf", "links.pdf", "outline.pdf", "encrypted.pdf",
        "sample.epub", "styled.epub", "illustrated.epub", "omnibus.epub"};
    private static void require(boolean ok) { if (!ok) throw new AssertionError("Fixture admission mismatch"); }
    public static void main(String[] args) throws Exception {
        Path fixtures = Path.of(args[0]);
        Path root = Files.createTempDirectory("study-assurance-corpus");
        try {
            for (String name : NAMES) {
                byte[] data = Files.readAllBytes(fixtures.resolve(name));
                String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
                File first = null;
                for (int i = 0; i < 3; i++) {
                    long start = System.nanoTime();
                    File file = StudyFiles.admit(root.toFile(), new ByteArrayInputStream(data));
                    long admitted = System.nanoTime();
                    StudyFiles.verifyEdition(file);
                    long verified = System.nanoTime();
                    require(file.getName().equals(digest + name.substring(name.lastIndexOf('.'))));
                    require(Arrays.equals(data, Files.readAllBytes(file.toPath())));
                    if (first == null) first = file; else require(first.equals(file));
                    System.out.printf(Locale.ROOT, "ASSURANCE_CORPUS,%s,%d,%d,%s,%.3f,%.3f%n",
                        name, i, data.length, digest, (admitted-start)/1_000_000.0, (verified-admitted)/1_000_000.0);
                }
            }
            require(root.toFile().listFiles().length == NAMES.length);
            System.out.println("PASS: eight checked-in publications, 24 verified immutable admissions");
        } finally {
            try (var walk = Files.walk(root)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
}
