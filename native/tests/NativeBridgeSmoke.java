import org.vaachak.supernote.nativebridge.NativeBridge;

public final class NativeBridgeSmoke {
    private NativeBridgeSmoke() { }
    private static void check(int actual, int expected) {
        if (actual != expected) throw new AssertionError(actual + " != " + expected);
    }
    public static void main(String[] args) {
        check(NativeBridge.contractVersion(), 1);
        check(NativeBridge.pageBytes(1404, 1872), 10513152);
        check(NativeBridge.pageBytes(0, 1), -1);
        check(NativeBridge.pageBytes(-1, 1), -1);
        check(NativeBridge.pageBytes(4096, 4096), -1);
        check(NativeBridge.validateStroke(new int[] {0, 0, 0, 1000000, 1000000, 1024}), 2);
        check(NativeBridge.validateStroke(new int[] {0, -1, 0}), -1);
        check(NativeBridge.validateStroke(new int[] {0, 0, 1025}), -1);
        check(NativeBridge.validateStroke(null), -1);
        check(NativeBridge.validateStroke(new int[0]), -1);
        check(NativeBridge.validateStroke(new int[2]), -1);
        check(NativeBridge.validateStroke(new int[18003]), -1);
        check(NativeBridge.validateStroke(new int[18000]), 6000);
        System.out.println("PASS: 13 JVM-to-native contract assertions");
    }
}
