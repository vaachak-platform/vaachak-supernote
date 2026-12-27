/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.Key;
import java.security.KeyStore;
import java.security.KeyStoreSpi;
import java.security.Provider;
import java.security.Security;
import java.security.cert.Certificate;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * TEST ONLY. API 27 JVM lacks device hardware/AndroidKeyStore. Supply a unique in-memory
 * software key for the single production learning alias, with no fallback in the app.
 * This runs the real encrypted store and cryptographic round trips, not hardware attestation.
 */
public final class StudyHostKeyStore implements AutoCloseable {
    private static final String NAME = "AndroidKeyStore";
    public static final String ALIAS = "org.vaachak.study.reader.learning.v2";
    private static SecretKey key;
    private final Provider provider;

    private StudyHostKeyStore(Provider provider) { this.provider = provider; }

    public static synchronized StudyHostKeyStore install() throws Exception {
        // Never replace a real or preexisting provider or alter a persistent key store.
        if (key != null || Security.getProvider(NAME) != null)
            throw new IllegalStateException("Expected isolated API 27 JVM with no AndroidKeyStore provider");
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        key = generator.generateKey();
        // Android's compile-time Provider API exposes the numeric-version constructor.
        Provider p = new Provider(NAME, 1.0, "Synthetic test-only learning key") {};
        p.put("KeyStore.AndroidKeyStore", MemoryStore.class.getName());
        if (Security.addProvider(p) == -1) {
            key = null;
            throw new IllegalStateException("Synthetic provider installation failed");
        }
        return new StudyHostKeyStore(p);
    }

    @Override public synchronized void close() {
        synchronized (StudyHostKeyStore.class) {
            if (Security.getProvider(NAME) != provider)
                throw new IllegalStateException("Unexpected provider replacement");
            Security.removeProvider(NAME);
            key = null;
        }
    }

    public static final class MemoryStore extends KeyStoreSpi {
        @Override public Key engineGetKey(String alias, char[] password) {
            return engineContainsAlias(alias) ? key : null;
        }
        @Override public boolean engineContainsAlias(String alias) { return ALIAS.equals(alias) && key != null; }
        @Override public Enumeration<String> engineAliases() {
            return Collections.enumeration(key == null ? Collections.emptyList() : Collections.singletonList(ALIAS));
        }
        @Override public int engineSize() { return key == null ? 0 : 1; }
        @Override public boolean engineIsKeyEntry(String alias) { return engineContainsAlias(alias); }
        @Override public boolean engineIsCertificateEntry(String alias) { return false; }
        @Override public Certificate[] engineGetCertificateChain(String alias) { return null; }
        @Override public Certificate engineGetCertificate(String alias) { return null; }
        @Override public String engineGetCertificateAlias(Certificate certificate) { return null; }
        @Override public Date engineGetCreationDate(String alias) { return engineContainsAlias(alias) ? new Date(0) : null; }
        @Override public void engineSetKeyEntry(String a, Key k, char[] p, Certificate[] c) { throw unsupported(); }
        @Override public void engineSetKeyEntry(String a, byte[] k, Certificate[] c) { throw unsupported(); }
        @Override public void engineSetCertificateEntry(String a, Certificate c) { throw unsupported(); }
        @Override public void engineDeleteEntry(String alias) { throw unsupported(); }
        @Override public void engineStore(OutputStream stream, char[] password) { throw unsupported(); }
        @Override public void engineLoad(InputStream stream, char[] password) {
            if (stream != null || password != null) throw unsupported();
        }
        private static UnsupportedOperationException unsupported() {
            return new UnsupportedOperationException("Read-only synthetic in-memory test key");
        }
    }

    /** Real JDK execution independent of Android/Robolectric, including authenticated AES. */
    public static void main(String[] args) throws Exception {
        byte[] sample = {1, 2, 3, 4};
        try (StudyHostKeyStore scope = install()) {
            KeyStore store = KeyStore.getInstance(NAME);
            store.load(null);
            Key a = store.getKey(ALIAS, null);
            if (a == null || store.getKey("other", null) != null || store.size() != 1)
                throw new AssertionError("Synthetic key isolation failed");
            javax.crypto.Cipher enc = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            enc.init(javax.crypto.Cipher.ENCRYPT_MODE, a);
            byte[] ciphertext = enc.doFinal(sample);
            javax.crypto.Cipher dec = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            dec.init(javax.crypto.Cipher.DECRYPT_MODE, store.getKey(ALIAS, null), enc.getParameters());
            if (!java.util.Arrays.equals(sample, dec.doFinal(ciphertext)))
                throw new AssertionError("Authenticated round trip failed");
        }
        if (Security.getProvider(NAME) != null) throw new AssertionError("Provider leaked");
        System.out.println("PASS: isolated test-only JCA key alias, real AES-GCM round trip and cleanup");
    }
}
