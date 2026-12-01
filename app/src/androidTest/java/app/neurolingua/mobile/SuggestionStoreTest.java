package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.time.LocalDate;
import java.util.UUID;

public class SuggestionStoreTest {
    final Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
    final LocalDate tuesday = LocalDate.of(2026,11,24);

    @Test public void lateDuplicateAndReviewedRequestsCannotChangeExaminerMarks() {
        try (AssessmentStore store = new AssessmentStore(ctx,null)) {
            long id = store.startOrResume(tuesday);
            store.saveDraft(id,0,"Lunes po","spoken");
            Assessment.Item previous = store.get(id).currentItem();
            store.saveInterpretation(id,previous,"Monday");
            assertNull(store.get(id).currentItem().suggestion());
            store.saveDraft(id,0,"Martes po","spoken-reviewed");
            store.confirm(id,0);
            store.saveInterpretation(id,previous,"Monday");
            Assessment.Item current = store.get(id).items().get(0);
            assertNull(current.suggestion());
            store.saveInterpretation(id,current,"REVIEW");
            assertNull(store.get(id).items().get(0).suggestion());
            store.saveInterpretation(id,current,"Tuesday");
            store.saveInterpretation(id,current,"Monday");
            assertEquals(Integer.valueOf(1),store.get(id).items().get(0).suggestion());
            assertNull(store.get(id).items().get(0).mark());
            for(int i=1;i<3;i++) {store.saveDraft(id,i,"Fixture","typed");store.confirm(id,i);}
            for(int i=0;i<3;i++) store.setReviewMark(id,i,0);
            assertTrue(store.finalizeScore(id));
            store.saveInterpretation(id,store.get(id).items().get(1),"November");
            assertNull(store.get(id).items().get(1).suggestion());
            assertEquals(0,store.get(id).score());
            store.startOrResume(tuesday);
            for (String intent : new String[]{"score","count","missed"}) {
                String reply=HelpAnswers.reply(intent,MariaLanguage.EN,store);
                assertFalse(reply.contains("2026")); assertFalse(reply.contains("November")); assertFalse(reply.contains("Martes"));
            }
        }
    }

    @Test public void migrationPreservesPreviousFinalMarkAndRawResponse() {
        String name="migration-fixture-" + UUID.randomUUID() + ".db";
        try {
            try (SQLiteDatabase prev=ctx.openOrCreateDatabase(name,0,null)) {
                prev.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY, day TEXT NOT NULL, status TEXT NOT NULL)");
                prev.execSQL("CREATE TABLE items (session_id INTEGER NOT NULL, position INTEGER NOT NULL, prompt TEXT NOT NULL, reference TEXT NOT NULL, answer TEXT NOT NULL, source TEXT NOT NULL, confirmed INTEGER NOT NULL, mark INTEGER, PRIMARY KEY(session_id,position))");
                prev.execSQL("INSERT INTO sessions VALUES(1,'2026-11-24','scored')");
                prev.execSQL("INSERT INTO items VALUES(1,0,'Synthetic weekday','Tuesday','Lunes po','typed',1,0)");
                prev.setVersion(1);
            }
            try(AssessmentStore current=new AssessmentStore(ctx,name)) {
                Assessment.Item old=current.get(1).items().get(0);
                assertEquals("Lunes po",old.answer()); assertEquals(Integer.valueOf(0),old.mark()); assertTrue(old.confirmed());
                assertNull(old.suggestion()); assertEquals("",old.interpretation()); assertEquals(0,current.get(1).score());
            }
        } finally {ctx.deleteDatabase(name);}
    }
}
