package org.vaachak.supernote.nativebridge;

/** Synchronous, bounded JNI contract. Use on committed batches, never on the live pen path. */
public final class NativeBridge {
    static {
        System.loadLibrary("vaachak_native");
    }

    private NativeBridge() { }

    public static native int contractVersion();

    /** RGBA bytes for an admissible raster; -1 if invalid or over budget. */
    public static native int pageBytes(int width, int height);

    /** Normalized x/y/pressure triples; point count on success, -1 if invalid. */
    public static native int validateStroke(int[] triples);
}
