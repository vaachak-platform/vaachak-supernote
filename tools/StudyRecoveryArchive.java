/* SPDX-License-Identifier: AGPL-3.0-only */
import dev.jraghavan.inkread.WorkspaceArchive;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Host command wrapper: compile together with WorkspaceArchive.java. */
public final class StudyRecoveryArchive {
    private static void require(boolean ok, String message) throws IOException { if (!ok) throw new IOException(message); }
    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !(args[0].equals("pack") || args[0].equals("unpack"))) throw new IllegalArgumentException("Usage: java -cp CLASSES StudyRecoveryArchive pack|unpack SOURCE DESTINATION");
        Console console = System.console(); if (console == null) throw new IOException("Interactive terminal required; never supply passwords as arguments");
        char[] pass = console.readPassword("Archive passphrase: "); if (pass == null) throw new IOException("Cancelled");
        try {
            if (args[0].equals("pack")) {
                char[] again = console.readPassword("Confirm passphrase: ");
                try { require(again != null && Arrays.equals(pass, again), "Passphrases differ"); } finally { if (again != null) Arrays.fill(again, '\0'); }
                WorkspaceArchive.pack(Path.of(args[1]), Path.of(args[2]), pass);
            } else WorkspaceArchive.unpack(Path.of(args[1]), Path.of(args[2]), pass);
            System.out.println("PASS: detached recovery archive operation completed; no live app activation");
        } finally { Arrays.fill(pass, '\0'); }
    }
}
