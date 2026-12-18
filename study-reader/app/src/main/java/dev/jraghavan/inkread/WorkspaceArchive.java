/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Shared detached recovery codec. Never point at a live application data directory.
 * No Android keys or database extraction. POSIX filesystem required.
 * VWA1 authenticates manifest, each bounded data chunk and terminal record independently.
 */
public final class WorkspaceArchive {
    private static final int MAGIC = 0x56574131, CHUNK = 65536, TAG = 16, HEADER = 28;
    private static final int MAX_FILES = 10000, MAX_MANIFEST = 4 * 1024 * 1024;
    private static final long MAX_FILE = 128L << 20, MAX_TOTAL = 2L << 30;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> PREFS = set("study_titles", "study_links", "study_ui", "study_source_positions", "bookmeta", "progress", "display", "typography", "stats", "daily", "dictionaries", "settings", "inkread", "shelf");
    private static final class Entry {
        final String name; final long size; final byte[] hash;
        Entry(String name, long size, byte[] hash) { this.name = name; this.size = size; this.hash = hash; }
    }
    private static Set<String> set(String... names) { return new HashSet<>(Arrays.asList(names)); }
    private static void require(boolean ok, String message) throws IOException { if (!ok) throw new IOException(message); }
    private static MessageDigest digest() throws GeneralSecurityException { return MessageDigest.getInstance("SHA-256"); }
    private static SecretKey derive(char[] pass, byte[] header) throws GeneralSecurityException, IOException {
        require(pass.length >= 12 && pass.length <= 128, "Passphrase must contain 12–128 characters");
        PBEKeySpec spec = new PBEKeySpec(pass, Arrays.copyOfRange(header, 4, 20), 600_000, 256);
        try {
            byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try { return new SecretKeySpec(key, "AES"); } finally { Arrays.fill(key, (byte)0); }
        } finally { spec.clearPassword(); }
    }
    private static final class Records {
        final byte[] header; final SecretKey key; int index;
        Records(byte[] header, char[] pass) throws GeneralSecurityException, IOException {
            require(header.length == HEADER && ByteBuffer.wrap(header).getInt() == MAGIC, "Unknown recovery archive");
            this.header = header; this.key = derive(pass, header);
        }
        private Cipher cipher(int mode, int size) throws GeneralSecurityException, IOException {
            require(index >= 0 && size >= 0 && size <= MAX_MANIFEST, "Record limit");
            byte[] nonce = ByteBuffer.allocate(12).put(header, 20, 8).putInt(index).array();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(128, nonce));
            cipher.updateAAD(header); cipher.updateAAD(ByteBuffer.allocate(8).putInt(index++).putInt(size).array());
            return cipher;
        }
        void write(DataOutputStream out, byte[] data, int size) throws IOException, GeneralSecurityException {
            out.writeInt(size); out.write(cipher(Cipher.ENCRYPT_MODE, size).doFinal(data, 0, size));
        }
        byte[] read(DataInputStream in, int maximum, int expected) throws IOException, GeneralSecurityException {
            int size = in.readInt(); require(size >= 0 && size <= maximum && (expected < 0 || size == expected), "Invalid record length");
            byte[] encrypted = new byte[size + TAG]; in.readFully(encrypted);
            return cipher(Cipher.DECRYPT_MODE, size).doFinal(encrypted);
        }
    }
    private static boolean safeName(String name) {
        if (name.length() > 512 || name.startsWith("/") || name.endsWith("/")) return false;
        String[] parts = name.split("/", -1);
        if (parts.length > 20) return false;
        for (String p : parts) if (!p.matches("[A-Za-z0-9._ -]{1,120}") || p.equals(".") || p.equals("..") || p.endsWith(".") || p.endsWith(" ")) return false;
        if (name.equals("learning.vbp") || name.equals("workspace.v1")) return true;
        if (parts.length == 2 && parts[0].equals("shared_prefs") && parts[1].endsWith(".xml"))
            return PREFS.contains(parts[1].substring(0, parts[1].length() - 4));
        if (parts.length < 2 || !parts[0].equals("files")) return false;
        if (parts.length == 2) return parts[1].equals("reader.db") || parts[1].equals("recents.json");
        return set("books", "study-notebook-meta", "bookmarks", "fonts").contains(parts[1]);
    }
    private static void validateInventory(List<Entry> entries) throws IOException {
        require(!entries.isEmpty() && entries.size() <= MAX_FILES, "Archive entry count limit");
        long total = 0; Set<String> names = new HashSet<>(); Map<String, String> dirs = new HashMap<>();
        for (Entry e : entries) {
            require(safeName(e.name) && e.size >= 0 && e.size <= MAX_FILE && e.hash.length == 32, "Invalid recovery entry");
            String lower = e.name.toLowerCase(Locale.ROOT);
            require(names.add(lower) && !dirs.containsKey(lower), "Duplicate or colliding recovery entry");
            for (int slash = lower.indexOf('/'); slash >= 0; slash = lower.indexOf('/', slash + 1)) {
                String dir = lower.substring(0, slash); require(!names.contains(dir), "File/directory collision");
                String original = e.name.substring(0, slash); String prior = dirs.putIfAbsent(dir, original);
                require(prior == null || prior.equals(original), "Case-colliding directories");
            }
            total += e.size; require(total <= MAX_TOTAL, "Archive total limit");
        }
    }
    private static byte[] hashFile(Path path, long expected) throws IOException, GeneralSecurityException {
        MessageDigest hash = digest(); byte[] buf = new byte[CHUNK]; long total = 0;
        try (InputStream in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            for (int n; (n = in.read(buf)) != -1;) { total += n; require(total <= expected, "Source changed during inventory"); hash.update(buf, 0, n); }
        }
        require(total == expected, "Source changed during inventory"); return hash.digest();
    }
    private static List<Entry> inventory(Path source) throws IOException, GeneralSecurityException {
        require(Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS), "Detached input directory required");
        List<Entry> entries = new ArrayList<>(); long total = 0; int scanned = 0;
        try (java.util.stream.Stream<Path> walk = Files.walk(source, 21)) {
            for (Iterator<Path> iter = walk.iterator(); iter.hasNext();) {
                Path path = iter.next(); if (path.equals(source)) continue;
                require(++scanned <= MAX_FILES * 2, "Inventory limit");
                require(!Files.isSymbolicLink(path), "Symbolic links are not supported");
                String name = source.relativize(path).toString().replace(File.separatorChar, '/');
                require(source.relativize(path).getNameCount() <= 20, "Directory depth limit");
                if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) continue;
                require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && safeName(name), "Unsupported file in detached inventory: " + name);
                long size = Files.size(path); total += size;
                require(size <= MAX_FILE && total <= MAX_TOTAL && entries.size() < MAX_FILES, "Inventory limit");
                entries.add(new Entry(name, size, hashFile(path, size)));
            }
        }
        entries.sort(Comparator.comparing(e -> e.name)); validateInventory(entries); return entries;
    }
    private static byte[] manifest(List<Entry> entries) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(buffer);
        out.writeInt(entries.size());
        for (Entry e : entries) { out.writeUTF(e.name); out.writeLong(e.size); out.write(e.hash); }
        require(buffer.size() <= MAX_MANIFEST, "Manifest too large"); return buffer.toByteArray();
    }
    private static List<Entry> parse(byte[] manifest) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(manifest));
        int count = in.readInt(); require(count > 0 && count <= MAX_FILES, "Invalid manifest count");
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) { String name = in.readUTF(); long size = in.readLong(); byte[] hash = new byte[32]; in.readFully(hash); entries.add(new Entry(name, size, hash)); }
        require(in.read() == -1, "Trailing manifest bytes"); validateInventory(entries); return entries;
    }
    private static Path freshParent(Path dest) throws IOException {
        require(!Files.exists(dest, LinkOption.NOFOLLOW_LINKS), "Destination already exists");
        Path parent = dest.getParent(); require(parent != null && Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS), "Existing trusted destination parent required");
        return parent;
    }
    private static void sync(Path path) throws IOException { try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) { channel.force(true); } }
    private static void publish(Path from, Path dest) throws IOException {
        Path parent = freshParent(dest); sync(parent);
        Files.move(from, dest, StandardCopyOption.ATOMIC_MOVE); sync(parent);
    }
    /** Stream a quiescent, detached inventory. The caller owns the destination stream. */
    public static void write(Path source, OutputStream destination, char[] pass) throws IOException, GeneralSecurityException {
        require(Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS), "Detached input directory required");
        source = source.toRealPath();
        List<Entry> entries = inventory(source); byte[] header = new byte[HEADER]; RANDOM.nextBytes(header); ByteBuffer.wrap(header).putInt(MAGIC);
        Records records = new Records(header, pass);
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(destination));
        out.write(header); byte[] manifest = manifest(entries); records.write(out, manifest, manifest.length);
        for (Entry e : entries) {
            byte[] buf = new byte[CHUNK]; long left = e.size; MessageDigest hash = digest();
            try (DataInputStream in = new DataInputStream(Files.newInputStream(source.resolve(e.name), LinkOption.NOFOLLOW_LINKS))) {
                while (left > 0) { int n = (int)Math.min(left, CHUNK); in.readFully(buf, 0, n); hash.update(buf, 0, n); records.write(out, buf, n); left -= n; }
                require(in.read() == -1 && MessageDigest.isEqual(hash.digest(), e.hash), "Detached source changed");
            } finally { Arrays.fill(buf, (byte)0); }
        }
        records.write(out, new byte[0], 0); out.flush();
    }
    public static void pack(Path source, Path dest, char[] pass) throws IOException, GeneralSecurityException {
        require(Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS), "Detached input directory required");
        source = source.toRealPath(); dest = dest.toAbsolutePath().normalize(); Path parent = freshParent(dest).toRealPath();
        require(!parent.startsWith(source), "Archive must be outside detached source");
        Path temp = Files.createTempFile(parent, ".vwa-", ".part", PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        try {
            try (FileOutputStream raw = new FileOutputStream(temp.toFile())) { write(source, raw, pass); raw.getFD().sync(); }
            publish(temp, dest);
        } finally { Files.deleteIfExists(temp); }
    }
    /** Authenticate and publish to an absent private directory. Caller owns input stream. */
    public static void read(InputStream source, Path dest, char[] pass) throws IOException, GeneralSecurityException {
        readInternal(source, dest, pass, false);
    }
    public static void readWorkspace(InputStream source, Path dest, char[] pass) throws IOException, GeneralSecurityException {
        readInternal(source, dest, pass, true);
    }
    private static void readInternal(InputStream source, Path dest, char[] pass, boolean workspaceOnly) throws IOException, GeneralSecurityException {
        dest = dest.toAbsolutePath().normalize(); Path parent = freshParent(dest).toRealPath();
        Path stage = null;
        DataInputStream in = new DataInputStream(new BufferedInputStream(source));
        try {
            byte[] header = new byte[HEADER]; in.readFully(header); Records records = new Records(header, pass);
            List<Entry> entries = parse(records.read(in, MAX_MANIFEST, -1));
            if (workspaceOnly) {
                boolean marker = false;
                for (Entry entry : entries) {
                    marker |= entry.name.equals("workspace.v1");
                    require(entry.name.equals("workspace.v1") || entry.name.equals("learning.vbp") ||
                        entry.name.startsWith("files/books/") || entry.name.startsWith("files/study-notebook-meta/"),
                        "Detached-only data cannot be activated");
                }
                require(marker, "Workspace format marker required");
            }
            stage = Files.createTempDirectory(parent, ".vwa-restore-", PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            for (Entry e : entries) {
                Path file = stage.resolve(e.name); Files.createDirectories(file.getParent());
                Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                MessageDigest hash = digest(); long left = e.size;
                try (FileOutputStream out = new FileOutputStream(file.toFile())) {
                    while (left > 0) {
                        int n = (int)Math.min(left, CHUNK); byte[] plain = records.read(in, CHUNK, n);
                        try { hash.update(plain); out.write(plain); } finally { Arrays.fill(plain, (byte)0); }
                        left -= n;
                    }
                    require(MessageDigest.isEqual(hash.digest(), e.hash), "Recovered content mismatch"); out.getFD().sync();
                }
            }
            records.read(in, 0, 0); require(in.read() == -1, "Trailing archive data");
            syncTree(stage); publish(stage, dest);
        } finally { if (stage != null && Files.exists(stage)) deleteTree(stage); }
    }
    public static void unpack(Path archive, Path dest, char[] pass) throws IOException, GeneralSecurityException {
        require(Files.isRegularFile(archive, LinkOption.NOFOLLOW_LINKS), "Regular archive required");
        try (InputStream in = Files.newInputStream(archive, LinkOption.NOFOLLOW_LINKS)) { read(in, dest, pass); }
    }
    public static void syncTree(Path root) throws IOException {
        try (java.util.stream.Stream<Path> walk = Files.walk(root)) {
            for (Path dir : walk.filter(Files::isDirectory).sorted(Comparator.reverseOrder()).collect(java.util.stream.Collectors.toList())) sync(dir);
        }
    }
    private static void deleteTree(Path dir) throws IOException {
        try (java.util.stream.Stream<Path> walk = Files.walk(dir)) { for (Path path : walk.sorted(Comparator.reverseOrder()).collect(java.util.stream.Collectors.toList())) Files.delete(path); }
    }
}
