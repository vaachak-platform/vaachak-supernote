/* SPDX-License-Identifier: AGPL-3.0-only */
import dev.jraghavan.inkread.WorkspaceArchive;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Host regression of the actual archive implementation, with synthetic data only. */
public final class StudyRecoveryArchiveTest {
    interface Operation { void run() throws Exception; }
    static void require(boolean ok) { if (!ok) throw new AssertionError("Recovery regression failed"); }
    static void rejects(Operation op) throws Exception {
        try { op.run(); } catch (IOException | java.security.GeneralSecurityException e) { return; }
        throw new AssertionError("Expected refusal");
    }
    static void rejectedManifest(String... names) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); DataOutputStream d = new DataOutputStream(b);
        d.writeInt(names.length); for (String name : names) { d.writeUTF(name); d.writeLong(0); d.write(new byte[32]); }
        Method parse = WorkspaceArchive.class.getDeclaredMethod("parse", byte[].class); parse.setAccessible(true);
        try { parse.invoke(null, b.toByteArray()); } catch (InvocationTargetException e) { if (e.getCause() instanceof IOException) return; throw e; }
        throw new AssertionError("Unsafe manifest accepted");
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("study-recovery-test-");
        char[] pass = "archive test passphrase".toCharArray(), wrong = "different test passphrase".toCharArray();
        try {
            Path source = root.resolve("source"); Path book = source.resolve("files/books/book.pdf"); Files.createDirectories(book.getParent());
            byte[] bytes = new byte[150_001]; new Random(7).nextBytes(bytes); Files.write(book, bytes);
            Files.createDirectories(source.resolve("files/books/book.inkread/annotations"));
            Files.write(source.resolve("files/books/book.inkread/annotations/page-0001.inkbin"), new byte[]{1,2,3});
            Files.createDirectories(source.resolve("shared_prefs")); Files.writeString(source.resolve("shared_prefs/study_titles.xml"), "<map />");
            Files.createFile(source.resolve("files/recents.json"));
            Path archive = root.resolve("archive.vwa"), dest = root.resolve("restored");
            WorkspaceArchive.pack(source, archive, pass); WorkspaceArchive.unpack(archive, dest, pass);
            require(Arrays.equals(bytes, Files.readAllBytes(dest.resolve("files/books/book.pdf"))));
            require(Arrays.equals(bytes, Files.readAllBytes(book)));
            require(Files.size(dest.resolve("files/recents.json")) == 0 && Files.readString(dest.resolve("shared_prefs/study_titles.xml")).equals("<map />"));
            System.out.println("PASS: authenticated multichunk round-trip, zero-length entry and original preservation");
            rejects(() -> WorkspaceArchive.unpack(archive, root.resolve("wrong"), wrong)); require(!Files.exists(root.resolve("wrong")));
            rejects(() -> WorkspaceArchive.unpack(archive, dest, pass));
            rejects(() -> WorkspaceArchive.pack(source, archive, pass));
            System.out.println("PASS: wrong passphrase and existing destination refusal");
            byte[] original = Files.readAllBytes(archive); byte[] tampered = original.clone(); tampered[tampered.length / 2] ^= 1;
            Path invalid = root.resolve("invalid.vwa"); Files.write(invalid, tampered);
            rejects(() -> WorkspaceArchive.unpack(invalid, root.resolve("bad"), pass)); require(!Files.exists(root.resolve("bad")));
            Files.write(invalid, Arrays.copyOf(original, original.length - 1)); rejects(() -> WorkspaceArchive.unpack(invalid, root.resolve("truncated"), pass));
            Files.write(invalid, Arrays.copyOf(original, original.length + 1)); rejects(() -> WorkspaceArchive.unpack(invalid, root.resolve("trailing"), pass));
            require(!Files.exists(root.resolve("truncated")) && !Files.exists(root.resolve("trailing")));
            try (var files = Files.list(root)) { require(files.noneMatch(p -> p.getFileName().toString().startsWith(".vwa-restore-"))); }
            System.out.println("PASS: tamper, truncation, trailing bytes and failed-stage cleanup");
            Files.write(source.resolve("files/reader.db-wal"), new byte[]{1});
            rejects(() -> WorkspaceArchive.pack(source, root.resolve("wal.vwa"), pass)); Files.delete(source.resolve("files/reader.db-wal"));
            Files.createSymbolicLink(source.resolve("files/books/symlink"), book);
            rejects(() -> WorkspaceArchive.pack(source, root.resolve("symlink.vwa"), pass)); Files.delete(source.resolve("files/books/symlink"));
            rejectedManifest("../outside"); rejectedManifest("files/books/../outside"); rejectedManifest("files/books/a", "files/books/A"); rejectedManifest("files/books/a", "files/books/a/b"); rejectedManifest("files/books/a/x", "files/books/A/y");
            System.out.println("PASS: journal, symlink, unsafe path and collision refusal");
            System.out.println("PASS: StudyRecoveryArchive host regression");
        } finally {
            Arrays.fill(pass, '\0'); Arrays.fill(wrong, '\0');
            try (var walk = Files.walk(root)) { for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        }
    }
}
