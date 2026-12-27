/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.io.*;
import java.util.*;

/** Runs without Android mocks; Gradle executes the same cases through JUnit. */
public final class StudyR3Checks {
    private StudyR3Checks() {}
    interface Run { void execute() throws Exception; }
    private static String repeat(String value,int count) { return String.join("", Collections.nCopies(count,value)); }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void reject(Run r) throws Exception {
        try { r.execute(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Accepted invalid source evidence");
    }
    private static String pin(int chapter, String id, int offset, int block) {
        return "{\"chapter_index\":" + chapter + ",\"chapter_id\":\"" + id +
                "\",\"chapter_start\":0,\"chapter_end\":2147483647,\"node_position\":0,\"text_offset\":" +
                offset + ",\"xpath\":[" + block + "]}";
    }
    private static String range(int chapter, String id, int first, int last, int block) {
        return "range:{\"start\":" + pin(chapter,id,first,block) + ",\"end\":" + pin(chapter,id,last,block) + "}";
    }
    private static final String FULL = range(0,"chapter",0,9,1);
    public static void startAndFinish() throws Exception {
        String suffix = range(0,"chapter",5,9,1), prefix = range(0,"chapter",0,3,1);
        StudyEpubRange.Evidence a = StudyEpubRange.accept("START",suffix,"56789",FULL,"0123456789");
        StudyEpubRange.Evidence b = StudyEpubRange.accept("FINISH",prefix,"0123",FULL,"0123456789");
        check(a.locator.equals(suffix) && a.text.equals("56789"));
        check(b.locator.equals(prefix) && b.text.equals("0123"));
        StudyEpubRange.Evidence m = StudyEpubRange.accept("INTERVENING",prefix,"0123",FULL,"0123456789");
        check(m.locator.equals(FULL) && m.text.equals("0123456789"));
    }
    public static void refusedEdges() throws Exception {
        reject(() -> StudyEpubRange.accept("START",range(0,"chapter",4,8,1),"45678",FULL,"0123456789"));
        reject(() -> StudyEpubRange.accept("START",range(0,"chapter",5,9,1),"wrong",FULL,"0123456789"));
        reject(() -> StudyEpubRange.accept("FINISH",range(0,"chapter",1,4,1),"1234",FULL,"0123456789"));
        reject(() -> StudyEpubRange.accept("FINISH",range(0,"chapter",0,4,1),"wrong",FULL,"0123456789"));
        reject(() -> StudyEpubRange.accept("START",range(0,"other",5,9,1),"56789",FULL,"0123456789"));
        reject(() -> StudyEpubRange.accept("OTHER",FULL,"0123456789",FULL,"0123456789"));
    }
    public static void refusedMalformed() throws Exception {
        for (String bad : Arrays.asList("", FULL + "x", FULL.replace("chapter_index\":0","chapter_index\":00"),
                FULL.replace("chapter_start\":0","chapter_start\":1"), FULL.replace("xpath\":[1]","xpath\":[1,2]"),
                FULL.replace("chapter","bad\\q"), range(0,"",0,9,1), range(0,"a",9,0,1),
                "range:{\"start\":{\"chapter_index\":0,\"chapter_id\":\"unterminated",
                range(0,"x\\uZZZZ",0,9,1),range(0,"x\\",0,9,1),range(0,repeat("a",8192),0,9,1))) {
            reject(() -> StudyEpubRange.accept("START",bad,"0123456789",FULL,"0123456789"));
        }
        for (String bad : Arrays.asList("", " 0123456789", "x\u0000", repeat("x",4097))) {
            reject(() -> StudyEpubRange.accept("START",FULL,bad,FULL,"0123456789"));
        }
    }
    public static void chapterAndOrdering() throws Exception {
        StudyEpubRange.next(FULL,range(0,"chapter",10,19,2));
        StudyEpubRange.next(FULL,range(1,"next",0,9,0));
        reject(() -> StudyEpubRange.next(FULL,range(0,"chapter",9,19,2)));
        reject(() -> StudyEpubRange.next(FULL,range(2,"next",0,9,0)));
        reject(() -> StudyEpubRange.next(FULL,range(1,"chapter",0,9,0)));
        reject(() -> StudyEpubRange.next(FULL,range(0,"foreign",10,19,2)));
        String escaped = range(0,"a\\\"b\\u0041\\/",0,9,1);
        check(StudyEpubRange.accept("START",escaped,"text",escaped,"text").locator.equals(escaped));
    }
    public static void overlayLifetime() throws Exception {
        StudySourceOverlay<String> overlay = new StudySourceOverlay<>();
        check(!overlay.active() && overlay.get("first",10)==null);
        Map<Integer,String> pages = new HashMap<>(); pages.put(10,"one"); pages.put(11,"two");
        overlay.begin("first",pages); pages.clear();
        check(overlay.active() && overlay.locator("first",10).equals("one"));
        check(overlay.get("first",10)==null && overlay.locator("first",12)==null);
        overlay.remember("first",10,"box1"); overlay.remember("first",11,"box2");
        check(overlay.get("first",10).equals("box1") && overlay.get("first",11).equals("box2"));
        overlay.remember("first",10,"updated");check(overlay.get("first",10).equals("updated"));
        check(overlay.get("second",10)==null && !overlay.active());
        check(overlay.locator("first",11)==null);
        overlay.begin("third",Collections.emptyMap());overlay.remember("third",0,"again");
        overlay.clear();check(!overlay.active() && overlay.get("third",0)==null);
    }
    public static void overlayBounds() throws Exception {
        StudySourceOverlay<String> overlay = new StudySourceOverlay<>();
        reject(() -> overlay.begin(null,Collections.emptyMap()));
        reject(() -> overlay.begin("key",Collections.singletonMap(-1,"range")));
        reject(() -> overlay.begin("key",Collections.singletonMap(0,"")));
        Map<Integer,String> pages = new HashMap<>();
        for (int i=0;i<9;i++) pages.put(i,"range");
        reject(() -> overlay.begin("key",pages));
        overlay.begin("key",Collections.emptyMap());
        reject(() -> overlay.remember("key",-1,"box"));
        reject(() -> overlay.remember("key",0,null));
        for (int i=0;i<8;i++) overlay.remember("key",i,"box");
        reject(() -> overlay.remember("key",8,"box"));
        reject(() -> overlay.remember("wrong",0,"box"));
    }
    public static void hashStream() throws Exception {
        check(StudyFiles.hashStream(new ByteArrayInputStream("abc".getBytes("UTF-8")))
            .equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
        for (int n : new int[]{0, -2, 65537}) {
            try {
                StudyFiles.hashStream(new InputStream() {
                    public int read() { return -1; }
                    public int read(byte[] b) { return n; }
                });
                throw new AssertionError("Invalid stream accepted");
            } catch (IOException expected) { check(expected.getMessage().contains("stream length")); }
        }
        try {
            StudyFiles.hashStream(new InputStream() {
                public int read() { return -1; }
                public int read(byte[] b) { return b.length; }
            });
            throw new AssertionError("Unbounded stream accepted");
        } catch (IOException expected) { check(expected.getMessage().contains("stream length")); }
    }
    public static void main(String[] args) throws Exception {
        startAndFinish(); refusedEdges(); refusedMalformed(); chapterAndOrdering();
        overlayLifetime(); overlayBounds(); hashStream();
        System.out.println("PASS: seven R3 production-source source-range, overlay and stream tests");
    }
}
