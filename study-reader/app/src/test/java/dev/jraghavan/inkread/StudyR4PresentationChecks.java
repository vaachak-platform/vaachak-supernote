/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Executable JVM checks shared by the JUnit suite and dependency-free host rehearsal. */
public final class StudyR4PresentationChecks {
    private static void eq(Object expected,Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + "; was " + actual);
    }
    private static void reject(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid input was accepted");
    }

    public static void routes() {
        eq(Arrays.asList("Today","Library","Notes","Tutor","Practice","Settings"),
            StudyR4Presentation.DESTINATIONS.stream().map(x->x.label).collect(Collectors.toList()));
        for (StudyR4Presentation.Destination d : StudyR4Presentation.DESTINATIONS)
            eq(d,StudyR4Presentation.destination(d.route));
        for (String route : Arrays.asList("Flashcards","Question bank","Exams","Results")) {
            eq(StudyR4Presentation.Destination.PRACTICE,StudyR4Presentation.destination(route));
            eq("Practice",StudyR4Presentation.parent(route));
        }
        for (String route : Arrays.asList("Planner","Curriculum","Evidence","Diagnostic history")) {
            eq(StudyR4Presentation.Destination.TUTOR,StudyR4Presentation.destination(route));
            eq("Tutor",StudyR4Presentation.parent(route));
        }
        eq("Library",StudyR4Presentation.parent("Document details"));
        eq("Library",StudyR4Presentation.parent("Collections"));
        eq("Notebooks",StudyR4Presentation.parent("Notebook details"));
        eq("Home",StudyR4Presentation.parent("Settings"));
        eq("Today",StudyR4Presentation.heading("Home"));
        eq("Notes",StudyR4Presentation.heading("Notebooks"));
        eq("Flashcards",StudyR4Presentation.heading("Flashcards"));
        reject(()->StudyR4Presentation.destination("Unknown"));
    }

    public static void typography() {
        for (float density : new float[]{0.75f,1f,1.25f,1.4125f,1.5f,2f,2.625f,3f,4f}) {
            for (int dp : new int[]{56,60}) {
                int pixels = StudyR4Presentation.minimumTargetPx(dp,density);
                if (pixels < dp*(double)density || pixels-1 >= dp*(double)density)
                    throw new AssertionError("Minimum touch target rounds incorrectly: "+dp+"dp at "+density);
            }
        }
        eq(85,StudyR4Presentation.minimumTargetPx(60,1.4125f));
        eq(80,StudyR4Presentation.minimumTargetPx(56,1.4125f));
        eq(60,StudyR4Presentation.minimumTargetPx(60,1f));
        eq(StudyR4Presentation.TextPreset.STANDARD,StudyR4Presentation.textPreset(null,false));
        eq(StudyR4Presentation.TextPreset.EXTRA_LARGE,StudyR4Presentation.textPreset(null,true));
        eq(StudyR4Presentation.TextPreset.EXTRA_LARGE,StudyR4Presentation.textPreset("unknown",true));
        for (StudyR4Presentation.TextPreset p : StudyR4Presentation.TextPreset.values())
            eq(p,StudyR4Presentation.textPreset(p.name(),false));
        eq(1f,StudyR4Presentation.TextPreset.STANDARD.multiplier);
        eq(1.1f,StudyR4Presentation.TextPreset.LARGE.multiplier);
        eq(1.2f,StudyR4Presentation.TextPreset.EXTRA_LARGE.multiplier);
        eq(1,StudyR4Presentation.gridColumns(559,StudyR4Presentation.TextPreset.STANDARD));
        eq(2,StudyR4Presentation.gridColumns(560,StudyR4Presentation.TextPreset.STANDARD));
        eq(1,StudyR4Presentation.gridColumns(560,StudyR4Presentation.TextPreset.EXTRA_LARGE));
        eq(2,StudyR4Presentation.gridColumns(720,StudyR4Presentation.TextPreset.EXTRA_LARGE));
    }

    private static List<String> ids(List<StudyR4Presentation.Document> docs) {
        return docs.stream().map(x->x.id).collect(Collectors.toList());
    }
    public static void catalog() {
        List<StudyR4Presentation.Document> docs = Arrays.asList(
            new StudyR4Presentation.Document("b", "Algebra","Ada","PDF",6),
            new StudyR4Presentation.Document("c", "History",null,"epub",5),
            new StudyR4Presentation.Document("a", "Algebra","Zoe","EPUB",3));
        eq(Arrays.asList("a","b","c"),ids(StudyR4Presentation.catalog(docs,"","All",false,null)));
        eq(Arrays.asList("b","c","a"),ids(StudyR4Presentation.catalog(docs," ","All",true,null)));
        eq(Collections.singletonList("b"),ids(StudyR4Presentation.catalog(docs," ADA ","pdf",false,null)));
        eq(Collections.singletonList("a"),ids(StudyR4Presentation.catalog(docs,"algebra","epub",false,null)));
        eq(Collections.singletonList("c"),ids(StudyR4Presentation.catalog(docs,"history","All",false,Collections.singleton("c"))));
        eq(Collections.emptyList(),StudyR4Presentation.catalog(docs,"unknown","All",false,null));
        eq(Collections.emptyList(),StudyR4Presentation.catalog(docs,"","All",false,Collections.emptySet()));
        eq(Arrays.asList("b","c","a"),ids(docs)); // Original source order is untouched.
    }

    public static void collectionNames() {
        eq("Study / 2026",StudyR4Presentation.collectionName("  Study / 2026 "));
        reject(()->StudyR4Presentation.collectionName(" "));
        reject(()->StudyR4Presentation.collectionName("Name\nwith control"));
        char[] longName = new char[101]; Arrays.fill(longName,'a');
        reject(()->StudyR4Presentation.collectionName(new String(longName)));
    }

    public static void countsAndStatus() {
        eq("0 cards", StudyR4Presentation.quantity(0, "card"));
        eq("1 linked card", StudyR4Presentation.quantity(1, "linked card"));
        eq("11 publications", StudyR4Presentation.quantity(11, "publication"));
        eq(5, StudyR4Presentation.topInset("Library", true, 994, 1f));
        eq(8, StudyR4Presentation.topInset("Library", false, 994, 1f));
        eq(7, StudyR4Presentation.topInset("Tutor", false, 994, 1f));
        eq(9, StudyR4Presentation.topInset("Tutor", true, 719, 1f));
        eq(9, StudyR4Presentation.topInset("Tutor", true, 994, 1.2f));
        eq(9, StudyR4Presentation.topInset("Home", false, 994, 1f));
        eq(8, StudyR4Presentation.bottomInset(9));
        eq(6, StudyR4Presentation.bottomInset(8));
        eq(5, StudyR4Presentation.bottomInset(6));
        eq(1,StudyR4Presentation.selectedCount(" 1 ",1,100));
        eq(100,StudyR4Presentation.selectedCount("100",120,100));
        reject(()->StudyR4Presentation.selectedCount("0",10,100));
        reject(()->StudyR4Presentation.selectedCount("11",10,100));
        reject(()->StudyR4Presentation.selectedCount("101",120,100));
        reject(()->StudyR4Presentation.selectedCount("x",10,100));
        eq("Answered",StudyR4Presentation.examStatus(true,false));
        eq("Unanswered",StudyR4Presentation.examStatus(false,false));
        eq("Answered · flagged",StudyR4Presentation.examStatus(true,true));
        eq("Unanswered · flagged",StudyR4Presentation.examStatus(false,true));
    }

    public static void intervals() {
        eq("1 day",StudyR4Presentation.interval(1,86_400_000));
        eq("365 days",StudyR4Presentation.interval(365,365L*86_400_000L));
        eq("10 min",StudyR4Presentation.interval(0,600_000));
        eq("1 min",StudyR4Presentation.interval(0,1));
        reject(()->StudyR4Presentation.interval(0,0));
    }

    public static void main(String[] args) {
        routes(); typography(); catalog(); collectionNames(); countsAndStatus(); intervals();
        System.out.println("PASS: six real R4 presentation rule checks (routes, typography + fractional-density touch minima, catalog, collection labels, counts/status, intervals)");
    }
}
