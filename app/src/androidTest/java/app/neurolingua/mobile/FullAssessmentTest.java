package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.time.LocalDate;

public class FullAssessmentTest {
    static final LocalDate DAY=LocalDate.of(2026,11,24);
    final Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
    AssessmentStore store;
    @Before public void open(){store=new AssessmentStore(ctx,null);}
    @After public void close(){store.close();}

    static ExamProtocol.Setup setup(boolean home,boolean fil,boolean spell) {
        return new ExamProtocol.Setup(home,fil,spell,false,"Wet","Test region","Test province","Test city","Test site","Two",
                new String[]{"river","table","leaf"},"bread","clock","brush","A synthetic phrase");
    }
    static String answer(Assessment s,int pos) {
        if (pos==10 || pos==18) return "leaf river table";
        if (pos==13) return s.visit().spelling() ? "d a e r b" : "93 86 79 72 65";
        return s.items().get(pos).reference();
    }
    long start(boolean home,boolean fil,boolean spell) {
        long id=store.full.start(DAY,setup(home,fil,spell));store.full.welcome(id);return id;
    }
    void finishSpoken(long id,boolean blank,boolean learn) {
        while(true) {
            Assessment s=store.get(id);
            int pos=s.currentItem().position();
            if(pos==24)break;
            if(pos==13 && s.visit().trials()==0)store.full.registration(id,learn?1:6,learn);
            if(pos==18 && !learn && !s.visit().home())store.full.confirm(id,pos,"Could not assess","unassessed");
            else store.full.confirm(id,pos,blank?"No response":answer(s,pos),blank?"no-response":"spoken");
        }
    }
    void observed(long id,int[] command,int read,int write,int copy) {
        store.full.handOver(id);store.full.observe(id,24,command);store.full.observe(id,27,new int[]{read});
        store.full.observe(id,28,new int[]{write});store.full.observe(id,29,new int[]{copy});
    }
    @Test public void fullPerfectBothFormsAttentionAlternativesAndLegacyCoexist() {
        for(boolean home:new boolean[]{false,true}) {
            long id=start(home,home,home);
            assertEquals(30,store.get(id).items().size());
            assertEquals(home?"date":"year",store.get(id).currentItem().type());
            assertEquals(id,store.full.start(DAY.plusDays(1),setup(!home,!home,!home)));
            assertEquals(DAY,store.get(id).day());
            finishSpoken(id,false,true);observed(id,new int[]{1,1,1},1,1,1);
            assertFalse(store.finalizeScore(id));store.acceptSuggestions(id);
            assertTrue(store.finalizeScore(id));assertEquals(30,store.get(id).score());
        }
        long legacy=store.startOrResume(DAY);
        assertFalse(store.get(legacy).full());assertEquals(3,store.get(legacy).items().size());
    }
    @Test public void partialAndZeroAreDifferentAndObservationCannotBeInferred() {
        long partial=start(false,false,false);finishSpoken(partial,true,false);
        store.full.observe(partial,24,new int[]{1,1,1});
        assertEquals(24,store.get(partial).currentItem().position());
        observed(partial,new int[]{1,0,-1},1,1,0);
        store.acceptSuggestions(partial);store.setReviewMark(partial,18,0);store.setReviewMark(partial,26,0);
        assertNull(store.get(partial).items().get(18).mark());assertNull(store.get(partial).items().get(26).mark());
        assertFalse(store.finalizeScore(partial));assertEquals(AssessmentStore.PENDING,store.get(partial).status());
        long zero=start(true,true,false); finishSpoken(zero,true,false);observed(zero,new int[]{0,0,0},0,0,0);
        store.acceptSuggestions(zero);assertTrue(store.finalizeScore(zero));assertEquals(0,store.get(zero).score());
    }
    @Test public void learningTrialAndMethodSwitchCannotDoubleCountOrOverwrite() {
        long id=start(false,false,false);
        for(int i=0;i<10;i++)store.full.confirm(id,i,"x","typed");
        store.saveDraft(id,10,"leaf river","spoken");
        store.saveDraft(id,10,"leaf river table","spoken");
        assertEquals("leaf river",store.get(id).currentItem().answer());
        store.full.confirm(id,10,"leaf river","spoken");
        store.full.confirm(id,10,"leaf river table","spoken");
        assertEquals("leaf river",store.get(id).items().get(12).answer());
        assertEquals(Integer.valueOf(0),store.get(id).items().get(11).suggestion());
        store.full.confirm(id,13,"too early","typed");assertFalse(store.get(id).items().get(13).confirmed());
        store.full.registration(id,2,true);store.full.registration(id,5,false);assertEquals(2,store.get(id).visit().trials());
        store.saveDraft(id,13,"93","typed");
        assertFalse(store.full.useSpelling(id,"wrong length"));assertTrue(store.full.useSpelling(id,"bread"));
        assertEquals("",store.get(id).currentItem().answer());
        store.full.confirm(id,13,"d a e x b","typed");assertEquals(Integer.valueOf(0),store.get(id).items().get(16).suggestion());
        assertFalse(store.full.useSpelling(id,"words"));
        store.full.confirm(id,18,"not river or leaf","typed");
        assertNull(store.get(id).items().get(18).suggestion());
        assertEquals(30,store.get(id).items().size());
    }
    @Test public void protectsNegativeAnswersPausesAndIncompleteCalculation() {
        long id=start(true,true,false);
        Assessment s=store.get(id);
        assertNull(ExamSuggestions.mark(s.items().subList(10,13),s.items().get(10),"not river","spoken"));
        assertNull(ExamSuggestions.mark(s.items().subList(13,18),s.items().get(15),"93 85 78 71 64","spoken"));
        assertNull(ExamSuggestions.mark(s.items().subList(13,18),s.items().get(13),"93 86","spoken"));
        assertEquals(Integer.valueOf(1),ExamSuggestions.mark(s.items().subList(10,13),s.items().get(10),"leaf at river po","spoken"));
        assertEquals(ExamProtocol.Request.REPEAT,ExamProtocol.control("Pakiulit po."));
        assertEquals(ExamProtocol.Request.PAUSE,ExamProtocol.control("Sandali lang po."));
        assertEquals(ExamProtocol.Request.HELP,ExamProtocol.control("How do I answer?"));
        assertNull(ExamProtocol.control("I think I need a break or maybe Tuesday"));
        assertSame(ExamProtocol.Cue.RECALL,ExamProtocol.cue(s.items().get(18).type()));
        assertFalse(ExamProtocol.Cue.RECALL.text(true).contains("leaf"));
    }
    @Test public void newFullVisitCanParkAndRestoreAnUnfinishedPilotAtomically() {
        long old=store.startOrResume(DAY);
        store.saveDraft(old,0,"Original draft","typed");
        long full=store.full.start(DAY.plusDays(1),setup(false,false,false),true);
        assertNotEquals(old,full);assertEquals(old,store.full.parkedPilot());
        assertFalse(store.full.resumePilot(old));
        assertEquals(full,store.full.start(DAY.plusDays(2),setup(true,true,true),true));
        store.saveDraft(old,0,"Late callback","spoken");store.confirm(old,0);
        assertEquals("Original draft",store.get(old).currentItem().answer());
        store.full.welcome(full);finishSpoken(full,false,true);observed(full,new int[]{1,1,1},1,1,1);
        assertTrue(store.full.resumePilot(old));assertEquals(old,store.latestId(AssessmentStore.ACTIVE));
        assertEquals(DAY,store.get(old).day());assertEquals(3,store.get(old).items().size());
    }
    @Test public void v1AndV2MigrationPreservesPartialAndScoredLegacyVisits() {
        for(int version:new int[]{1,2}) {
            String name="migration-mmse30-"+version+".db";
            ctx.deleteDatabase(name);
            try {
                try(SQLiteDatabase db=ctx.openOrCreateDatabase(name,0,null)) {
                    db.execSQL("CREATE TABLE sessions(id INTEGER PRIMARY KEY,day TEXT,status TEXT)");
                    db.execSQL("CREATE TABLE items(session_id INTEGER,position INTEGER,prompt TEXT,reference TEXT,answer TEXT,source TEXT,confirmed INTEGER,mark INTEGER"
                            +(version==2?",interpretation TEXT NOT NULL DEFAULT '',suggestion INTEGER":"")+",PRIMARY KEY(session_id,position))");
                    for(int i=1;i<=2;i++) {
                        db.execSQL("INSERT INTO sessions VALUES(?,?,?)",new Object[]{i,DAY.toString(),i==1?"scored":"active"});
                        for(int j=0;j<3;j++) db.execSQL("INSERT INTO items(session_id,position,prompt,reference,answer,source,confirmed,mark) VALUES(?,?,?,?,?,?,?,?)",
                                new Object[]{i,j,"pilot","Tuesday",i==2&&j>0?"":"Tuesday","typed",i==1?1:0,i==1?1:null});
                    }
                    db.setVersion(version);
                }
                try(AssessmentStore migrated=new AssessmentStore(ctx,name)) {
                    assertEquals(3,migrated.get(1).score());assertEquals(3,migrated.get(1).items().size());
                    assertEquals("Tuesday",migrated.get(2).currentItem().answer());
                    assertFalse(migrated.get(2).full());
                    assertEquals(2,migrated.full.start(DAY,setup(false,false,false)));
                }
            } finally {ctx.deleteDatabase(name);}
        }
    }
}
