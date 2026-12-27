/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

/** Exercise the actual passive witness logic (not Android event delivery). */
public final class StudyQaDispatchEvidenceChecks {
    private static final int SOURCE=4098, FINGER=1;
    private static StudyQaDispatchEvidence witness(int terminal) {
        return new StudyQaDispatchEvidence(100L,100f,200f,terminal,SOURCE,FINGER);
    }
    private static void record(StudyQaDispatchEvidence w,int action,boolean consumed) {
        w.observed(100,150+action,action,SOURCE,FINGER,1,100f,200f,consumed);
    }
    private static void require(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
    public static void main(String[] args) {
        for(int terminal:new int[]{1,3}) {
            StudyQaDispatchEvidence w=witness(terminal);
            require(!w.accepted(),"missing input incorrectly passed");
            record(w,0,true);require(!w.accepted(),"terminal event missing");
            record(w,terminal,true);require(w.accepted(),"valid gesture rejected");
            record(w,terminal,true);require(!w.accepted(),"duplicate event passed");
        }
        StudyQaDispatchEvidence w=witness(1); record(w,1,true); record(w,0,true);require(!w.accepted(),"reordered events passed");
        w=witness(1);record(w,0,true);record(w,1,false);require(!w.accepted(),"unconsumed event passed");
        w=witness(3);record(w,0,true);record(w,1,true);require(!w.accepted(),"UP substituted for CANCEL");
        w=witness(1);w.observed(99,150,0,SOURCE,FINGER,1,100,200,true);record(w,1,true);require(!w.accepted(),"foreign gesture passed");
        w=witness(1);w.observed(100,150,0,8194,FINGER,1,100,200,true);record(w,1,true);require(!w.accepted(),"wrong source passed");
        w=witness(1);w.observed(100,150,0,SOURCE,2,1,100,200,true);record(w,1,true);require(!w.accepted(),"stylus substituted for finger");
        w=witness(1);w.observed(100,150,0,SOURCE,FINGER,2,100,200,true);record(w,1,true);require(!w.accepted(),"multitouch substituted");
        w=witness(1);w.observed(100,150,0,SOURCE,FINGER,1,105,200,true);record(w,1,true);require(!w.accepted(),"misdirected touch passed");
        w=witness(1);w.observed(100,150,0,SOURCE,FINGER,1,Float.NaN,200,true);record(w,1,true);require(!w.accepted(),"NaN coordinate passed");
        System.out.println("PASS: actual dispatch witness distinguishes missing, incomplete, reordered, duplicate, unconsumed, misdirected, foreign, wrong source/tool, multitouch and substituted CANCEL; valid UP/CANCEL accepted");
    }
}
