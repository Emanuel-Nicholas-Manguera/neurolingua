package app.neurolingua.mobile;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

final class FullVisits {
    private final AssessmentStore store;
    FullVisits(AssessmentStore store) { this.store=store; }

    static void create(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE full_visits (session_id INTEGER PRIMARY KEY REFERENCES sessions(id), "
                + "home INTEGER NOT NULL, filipino INTEGER NOT NULL, spelling INTEGER NOT NULL, "
                + "trials INTEGER NOT NULL DEFAULT 0, learned INTEGER NOT NULL DEFAULT 0, "
                + "handed_over INTEGER NOT NULL DEFAULT 0, welcomed INTEGER NOT NULL DEFAULT 0, "
                + "prompt_presented INTEGER NOT NULL DEFAULT 0, examiner_reads INTEGER NOT NULL DEFAULT 0)");
    }

    Assessment.Visit visit(long id) {
        try (Cursor r=store.getReadableDatabase().rawQuery("SELECT home,filipino,spelling,trials,learned,"
                + "handed_over,welcomed,prompt_presented,examiner_reads FROM full_visits WHERE session_id=?",new String[]{String.valueOf(id)})) {
            return r.moveToFirst() ? new Assessment.Visit(r.getInt(0)!=0,r.getInt(1)!=0,r.getInt(2)!=0,
                    r.getInt(3),r.getInt(4)!=0,r.getInt(5)!=0,r.getInt(6)!=0,r.getInt(7)!=0,r.getInt(8)!=0) : null;
        }
    }

    long start(LocalDate day, ExamProtocol.Setup setup) { return start(day,setup,false); }
    long start(LocalDate day, ExamProtocol.Setup setup,boolean parkCurrentPilot) {
        return start(day,ExamProtocol.points(setup,day),setup.home(),setup.filipino(),setup.spelling(),
                setup.examinerReads(),parkCurrentPilot,0);
    }

    long startPhilippine(ZonedDateTime start, boolean filipino, boolean spelling, boolean examinerReads) {
        ZonedDateTime local=start.withZoneSameInstant(PhilippineOrientation.ZONE);
        return start(local.toLocalDate(),ExamProtocol.philippinePoints(local,spelling),true,filipino,
                spelling,examinerReads,true,local.toInstant().toEpochMilli());
    }

    private long start(LocalDate day,List<ExamProtocol.Point> points,boolean home,boolean filipino,
                       boolean spelling,boolean examinerReads,boolean parkCurrentPilot,long locationStart) {
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try {
            long id=store.latestId(AssessmentStore.ACTIVE);
            if (parkCurrentPilot && id!=0 && (visit(id)==null || locationStart!=0 && !isPhilippine(id))) {
                db.execSQL("UPDATE sessions SET parked=1 WHERE id=? AND status='active'",new Object[]{id});
                id=0;
            }
            if (id==0) {
                ContentValues session=new ContentValues();
                session.put("day",day.toString());
                session.put("status",AssessmentStore.ACTIVE);
                id=db.insertOrThrow("sessions",null,session);
                db.execSQL("INSERT INTO full_visits(session_id,home,filipino,spelling,examiner_reads,welcomed) VALUES(?,?,?,?,?,?)",
                        new Object[]{id,home?1:0,filipino?1:0,spelling?1:0,examinerReads?1:0,locationStart!=0?1:0});
                if(locationStart!=0)
                    db.execSQL("INSERT INTO orientation_capture(session_id,started_ms) VALUES(?,?)", new Object[]{id,locationStart});
                for (int pos=0;pos<points.size();pos++) {
                    ExamProtocol.Point point=points.get(pos);
                    ContentValues row=new ContentValues();
                    row.put("session_id",id); row.put("position",pos); row.put("criterion",point.key());
                    row.put("prompt",point.label()); row.put("reference",point.reference());
                    db.insertOrThrow("items",null,row);
                }
            }
            db.setTransactionSuccessful();
            return id;
        } finally { db.endTransaction(); }
    }

    static void createOrientation(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE orientation_capture (session_id INTEGER PRIMARY KEY REFERENCES sessions(id), "
                +"started_ms INTEGER NOT NULL, settled INTEGER NOT NULL DEFAULT 0)");
    }

    long pendingLocation(long id) {
        try(Cursor row=store.getReadableDatabase().rawQuery("SELECT started_ms FROM orientation_capture "
                +"JOIN sessions ON sessions.id=session_id WHERE session_id=? AND settled=0 AND status='active'",
                new String[]{Long.toString(id)})) {return row.moveToFirst() ? row.getLong(0) : 0;}
    }

    boolean isPhilippine(long id) {
        try(Cursor row=store.getReadableDatabase().rawQuery("SELECT 1 FROM orientation_capture WHERE session_id=?",
                new String[]{Long.toString(id)})) {return row.moveToFirst();}
    }

    void settleLocation(long id, PhilippineOrientation.Place place) {
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try {
            if(pendingLocation(id)==0) return;
            List<Assessment.Item> items=store.get(id).items();
            String[] references=place.references();
            for(int i=0;i<references.length;i++) {
                String ref=references[i];
                Assessment.Item item=items.get(5+i);
                if(ref.trim().isEmpty() || !PhilippineOrientation.placeKey(item.type()) || item.mark()!=null) continue;
                ContentValues values=new ContentValues();
                values.put("reference",ref);
                if(item.confirmed() && !item.source().equals("unassessed")) {
                    Integer mark=item.source().equals("no-response") ? 0
                            : PhilippineOrientation.suggestion(item.type(),ref,item.answer());
                    if(mark!=null) {values.put("suggestion",mark);values.put("interpretation","Reference comparison");}
                }
                db.update("items",values,"session_id=? AND position=? AND reference='' AND mark IS NULL",key(id,item.position()));
            }
            db.execSQL("UPDATE orientation_capture SET settled=1 WHERE session_id=?",new Object[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private static final String AT_POSITION=" WHERE session_id=? AND (SELECT MIN(position) FROM items WHERE session_id=? AND confirmed=0)=?";
    void welcome(long id) {
        store.getWritableDatabase().execSQL("UPDATE full_visits SET welcomed=1 WHERE session_id=?",new Object[]{id});
    }
    void presented(long id,int pos) {
        store.getWritableDatabase().execSQL("UPDATE full_visits SET prompt_presented=1"+AT_POSITION,new Object[]{id,id,pos});
    }
    void registration(long id,int trials,boolean learned) {
        if (trials<1 || trials>6) throw new IllegalArgumentException("Expected one to six trials");
        store.getWritableDatabase().execSQL("UPDATE full_visits SET trials=?,learned=?"+AT_POSITION+" AND trials=0",
                new Object[]{trials,learned?1:0,id,id,13});
    }
    boolean useSpelling(long id,String word) {
        String normalized=ExamProtocol.normal(word);
        if (!normalized.matches("\\p{L}{5}")) return false;
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try {
            Assessment session=store.get(id);
            if (session==null || !session.full() || session.visit().spelling() || session.currentItem()==null
                    || session.currentItem().position()!=13 || session.visit().trials()==0) return false;
            String reversed=new StringBuilder(normalized).reverse().toString();
            for (int i=0;i<5;i++) {
                db.execSQL("UPDATE items SET criterion='spell',reference=?,answer='',source='' WHERE session_id=? AND position=?",
                        new Object[]{reversed.substring(i,i+1),id,13+i});
            }
            db.execSQL("UPDATE full_visits SET spelling=1,prompt_presented=0 WHERE session_id=?",new Object[]{id});
            db.setTransactionSuccessful();
            return true;
        } finally { db.endTransaction(); }
    }
    void handOver(long id) {
        store.getWritableDatabase().execSQL("UPDATE full_visits SET handed_over=1"+AT_POSITION,new Object[]{id,id,24});
    }

    void confirm(long id,int pos,String answer,String source) {
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try {
            Assessment session=store.get(id);
            if (session==null || !session.full() || session.currentItem()==null || session.currentItem().position()!=pos
                    || pos>=24 || answer.trim().isEmpty() || !session.visit().welcomed()
                    || (pos>=13 && session.visit().trials()==0)) return;
            if (pos==18 && (session.visit().trials()<0 || (!session.visit().home() && !session.visit().learned())) && !source.equals("unassessed")) return;
            List<Assessment.Item> group=session.items().subList(pos,pos+ExamProtocol.count(pos));
            for (Assessment.Item item:group) {
                ContentValues v=new ContentValues();
                v.put("answer",answer.trim()); v.put("source",source); v.put("confirmed",1);
                Integer suggestion=ExamSuggestions.mark(group,item,answer,source);
                if (suggestion!=null) { v.put("suggestion",suggestion); v.put("interpretation","Reference comparison"); }
                db.update("items",v,"session_id=? AND position=? AND confirmed=0",key(id,item.position()));
            }
            if (pos==10 && source.equals("unassessed")) {
                db.execSQL("UPDATE full_visits SET trials=-1 WHERE session_id=?",new Object[]{id});
            } else if (pos==10 && isPhilippine(id)) {
                // The selected boxes form scores the first repetition and proceeds to attention.
                db.execSQL("UPDATE full_visits SET trials=1 WHERE session_id=?",new Object[]{id});
            }
            db.execSQL("UPDATE full_visits SET prompt_presented=0 WHERE session_id=?",new Object[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void observe(long id,int pos,int[] marks) {
        if (pos<24 || pos>=30 || (pos==24 ? marks.length!=3 : pos<27 || marks.length!=1))
            throw new IllegalArgumentException("Invalid observer task");
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try {
            Assessment current=store.get(id);
            if (current==null || !current.full() || !current.visit().handedOver()
                    || current.currentItem()==null || current.currentItem().position()!=pos) return;
            for (int i=0;i<marks.length;i++) {
                int mark=marks[i];
                if (mark < -1 || mark>1) throw new IllegalArgumentException("Invalid observation");
                ContentValues row=new ContentValues();
                row.put("confirmed",1);
                row.put("source",mark<0 ? "unassessed" : "observed");
                row.put("answer",mark<0 ? "Could not observe" : mark==1 ? "Observed · met" : "Observed · unmet");
                if (mark>=0) row.put("mark",mark);
                db.update("items",row,"session_id=? AND position=?",key(id,pos+i));
            }
            if (pos==29) db.execSQL("UPDATE sessions SET status='pending' WHERE id=? AND status='active'",new Object[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    private static String[] key(long id,int pos) { return new String[]{Long.toString(id),Integer.toString(pos)}; }
    long parkedPilot() {
        try (Cursor rows=store.getReadableDatabase().rawQuery("SELECT id FROM sessions WHERE parked=1 AND status='active' ORDER BY id DESC LIMIT 1",null)) {
            return rows.moveToFirst() ? rows.getLong(0) : 0;
        }
    }
    boolean resumePilot(long id) {
        ContentValues values=new ContentValues();
        values.put("parked",0);
        return store.getWritableDatabase().update("sessions",values,"id=? AND parked=1 AND status='active' AND "
                +"NOT EXISTS(SELECT 1 FROM sessions WHERE status='active' AND parked=0)",new String[]{Long.toString(id)})==1;
    }
    List<Long> pendingIds() { return idsWithStatus(AssessmentStore.PENDING); }
    List<Long> idsWithStatus(String status) {
        List<Long> ids=new ArrayList<>();
        try (Cursor r=store.getReadableDatabase().rawQuery("SELECT id FROM sessions WHERE status=? ORDER BY id DESC",new String[]{status})) {
            while(r.moveToNext()) ids.add(r.getLong(0));
        }
        return ids;
    }
}
