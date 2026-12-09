package app.neurolingua.mobile;

import static org.junit.Assert.*;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.LocalDate;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class AssessmentStoreTest {
    private AssessmentStore store;
    private final LocalDate day = LocalDate.of(2026, 11, 24);

    @Before public void setUp() {
        store = new AssessmentStore(InstrumentationRegistry.getInstrumentation().getTargetContext(), null);
    }

    @After public void close() {
        store.close();
    }

    @Test public void resumePreservesReferenceDateAndUnconfirmedTranscript() {
        long id = store.startOrResume(day);
        store.saveDraft(id, 3, " Tuesday ", "typed");
        assertEquals(id, store.startOrResume(day.plusDays(1)));
        Assessment session = store.get(id);
        assertEquals(day, session.day());
        Assessment.Item weekday = session.items().get(3);
        assertEquals("Tuesday", weekday.reference());
        assertEquals("Tuesday", weekday.answer());
        assertEquals("typed", weekday.source());
    }

    @Test public void onlyConfirmedAnswersCanCompleteAnUnscoredSession() {
        long id = store.startOrResume(day);
        store.confirm(id, 0);
        assertEquals(0, store.get(id).currentItem().position());
        store.saveDraft(id, 2, "2026", "spoken");
        store.confirm(id, 2);
        assertFalse(store.get(id).items().get(2).confirmed());
        int count = store.get(id).items().size();
        for (int i = 0; i < count; i++) {
            store.saveDraft(id, i, "response " + i, "typed");
            store.confirm(id, i);
            store.confirm(id, i);
            store.saveDraft(id, i, "late callback", "spoken");
            assertEquals("response " + i, store.get(id).items().get(i).answer());
        }
        assertNull(store.get(id).currentItem());
        assertEquals(id, store.latestId(AssessmentStore.PENDING));
        assertEquals(0, store.latestId(AssessmentStore.SCORED));
        assertNotEquals(id, store.startOrResume(day));
    }

    @Test public void incompleteMarksStayPendingAndFinalScoresAreStable() {
        long id = store.startOrResume(day);
        store.setReviewMark(id, 0, 1);
        assertNull(store.get(id).items().get(0).mark());
        assertFalse(store.finalizeScore(id));
        int count = store.get(id).items().size();
        for (int i = 0; i < count; i++) {
            store.saveDraft(id, i, "test response", "typed");
            store.confirm(id, i);
        }
        store.setReviewMark(id, 0, 1);
        assertFalse(store.finalizeScore(id));
        assertEquals(AssessmentStore.PENDING, store.get(id).status());
        for (int i = 1; i < count; i++) store.setReviewMark(id, i, i == 1 ? 1 : 0);
        assertTrue(store.finalizeScore(id));
        store.setReviewMark(id, 1, 1);
        assertFalse(store.finalizeScore(id));
        assertEquals(2, store.get(id).score());
    }

    @Test public void newProtocolHasThirtyPointsAndSupportsPartialCredit() {
        long id = store.startOrResume(day);
        Assessment session = store.get(id);
        assertEquals(24, session.items().size());
        assertEquals(AssessmentProtocol.MAX_POINTS, session.totalPoints());
        int registration = session.items().stream()
                .filter(item -> item.section().equals("Registration"))
                .findFirst().orElseThrow().position();
        assertEquals(3, session.items().get(registration).maxPoints());

        for (int i = 0; i < session.items().size(); i++) {
            store.saveDraft(id, i, "response " + i, "typed");
            store.confirm(id, i);
        }
        for (Assessment.Item item : store.get(id).items()) {
            int mark = item.position() == registration ? 2 : 0;
            store.setReviewMark(id, item.position(), mark);
        }
        try {
            store.setReviewMark(id, registration, 4);
            fail("Marks above an item's maximum should be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("maximum"));
        }
        assertTrue(store.finalizeScore(id));
        assertEquals(2, store.get(id).score());
        assertEquals(30, store.get(id).totalPoints());
    }

    @Test public void noResponseIsConfirmedAndAdvancesTheAssessment() {
        long id = store.startOrResume(day);

        store.confirmNoResponse(id, 0);

        Assessment session = store.get(id);
        assertEquals("No response", session.items().get(0).answer());
        assertEquals("no-response", session.items().get(0).source());
        assertTrue(session.items().get(0).confirmed());
        assertEquals(1, session.currentItem().position());
    }

    @Test public void v1ActiveSessionUpgradeExpandsProtocolAndPreservesAnswers() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String databaseName = "legacy-assessment-upgrade.db";
        context.deleteDatabase(databaseName);
        SQLiteOpenHelper legacy = new SQLiteOpenHelper(context, databaseName, null, 1) {
            @Override public void onCreate(SQLiteDatabase db) {
                db.execSQL("CREATE TABLE sessions (id INTEGER PRIMARY KEY, day TEXT NOT NULL, "
                        + "status TEXT NOT NULL CHECK(status IN ('active','pending','scored')))");
                db.execSQL("CREATE UNIQUE INDEX one_active_test ON sessions(status) WHERE status='active'");
                db.execSQL("CREATE TABLE items (session_id INTEGER NOT NULL REFERENCES sessions(id), "
                        + "position INTEGER NOT NULL, prompt TEXT NOT NULL, reference TEXT NOT NULL, "
                        + "answer TEXT NOT NULL DEFAULT '', source TEXT NOT NULL DEFAULT '', "
                        + "confirmed INTEGER NOT NULL DEFAULT 0, mark INTEGER CHECK(mark IN (0,1)), "
                        + "PRIMARY KEY(session_id, position))");
            }

            @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
                throw new IllegalStateException("Unexpected legacy database upgrade");
            }
        };
        SQLiteDatabase legacyDb = legacy.getWritableDatabase();
        ContentValues session = new ContentValues();
        session.put("day", day.toString());
        session.put("status", AssessmentStore.ACTIVE);
        long id = legacyDb.insertOrThrow("sessions", null, session);
        String[] prompts = {"What day of the week is it?", "What month is it?", "What year is it?"};
        String[] references = {"Tuesday", "November", "2026"};
        String[] answers = {"Tuesday", "November", "2026"};
        for (int position = 0; position < prompts.length; position++) {
            ContentValues item = new ContentValues();
            item.put("session_id", id);
            item.put("position", position);
            item.put("prompt", prompts[position]);
            item.put("reference", references[position]);
            item.put("answer", answers[position]);
            item.put("source", "typed");
            item.put("confirmed", position == 0 ? 1 : 0);
            legacyDb.insertOrThrow("items", null, item);
        }
        legacy.close();

        try (AssessmentStore upgraded = new AssessmentStore(context, databaseName)) {
            Assessment migrated = upgraded.get(id);
            assertEquals(24, migrated.items().size());
            assertEquals(30, migrated.totalPoints());
            assertEquals("2026", migrated.items().get(0).answer());
            assertEquals("Tuesday", migrated.items().get(3).answer());
            assertTrue(migrated.items().get(3).confirmed());
            assertEquals(0, migrated.currentItem().position());
        } finally {
            context.deleteDatabase(databaseName);
        }
    }

    @Test public void scoredHistoryIsNewestFirstAndExcludesUnscoredSessions() {
        long older = score(day, 1);
        long pending = store.startOrResume(day.plusDays(1));
        for (int i = 0; i < store.get(pending).items().size(); i++) {
            store.saveDraft(pending, i, "response " + i, "typed");
            store.confirm(pending, i);
        }
        long newer = score(day.plusDays(2), 0);

        List<Assessment> history = store.scoredHistory();

        assertEquals(2, history.size());
        assertEquals(newer, history.get(0).id());
        assertEquals(older, history.get(1).id());
        assertTrue(history.stream().allMatch(item -> AssessmentStore.SCORED.equals(item.status())));
    }

    @Test public void selfAdministeredCompletionCanFinalizeDirectlyAsScored() {
        long id = store.startOrResume(day, AssessmentStore.SELF_ADMINISTERED);
        assertTrue(store.isSelfAdministered(id));
        for (int i = 0; i < store.get(id).items().size(); i++) {
            store.saveDraft(id, i, "response " + i, "self-typed");
            store.confirm(id, i);
        }
        java.util.Map<Integer, Integer> marks = new java.util.HashMap<>();
        for (Assessment.Item item : store.get(id).items()) {
            marks.put(item.position(), item.maxPoints());
        }
        store.finalizeAutoScore(id, marks);
        assertEquals(AssessmentStore.SCORED, store.get(id).status());
        assertEquals(30, store.get(id).score());
    }

    @Test public void selfAdministeredLocationIsSnapshottedAndAutoScoreUsesIt() {
        long id = store.startOrResume(day, AssessmentStore.SELF_ADMINISTERED);
        java.util.Map<String, String> location = java.util.Map.of(
                "region", "National Capital Region (NCR)",
                "district", "Metro Manila - First District (Manila)",
                "city", "Manila",
                "building", "Home / Residence - Apartment",
                "floor", "2nd Floor");
        store.setSelfAssessmentLocation(id, location);

        Assessment assessment = store.get(id);
        for (AssessmentProtocol.Prompt prompt : AssessmentProtocol.prompts(day)) {
            Assessment.Item item = assessment.items().get(
                    AssessmentProtocol.prompts(day).indexOf(prompt));
            String answer = switch (prompt.key()) {
                case "year" -> "2026";
                case "month" -> "November";
                case "date" -> "24";
                case "weekday" -> "Tuesday";
                case "season" -> "wet"; // November in the legacy protocol.
                case "state" -> "NCR";
                case "county" -> location.get("district");
                case "city" -> "Manila";
                case "building" -> "Home / Residence";
                case "floor" -> "2nd Floor";
                case "registration", "recall" -> "Chair, Apple, River";
                case "subtraction_1" -> "93";
                case "subtraction_2" -> "86";
                case "subtraction_3" -> "79";
                case "subtraction_4" -> "72";
                case "subtraction_5" -> "65";
                case "pencil" -> "pencil";
                case "watch" -> "watch";
                case "repetition" -> "No ifs, ands, or buts.";
                case "command" -> "Command steps: circle=1, square=1, complete=1";
                case "reading" -> "Confirmed: I have followed the instruction above";
                case "writing" -> "I walk at home.";
                case "drawing" -> "1 point - 2 closed 5-sided figures detected with valid intersection";
                default -> throw new IllegalStateException(prompt.key());
            };
            store.saveDraft(id, item.position(), answer, "self-test");
            store.confirm(id, item.position());
        }

        java.util.Map<Integer, Integer> marks = SelfAdministeredScorer.score(store.get(id));

        assertEquals(30, marks.values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(AssessmentStore.ACTIVE, store.get(id).status());
        store.finalizeAutoScore(id, marks);
        assertEquals(AssessmentStore.SCORED, store.get(id).status());
        assertEquals(30, store.get(id).score());
    }

    @Test public void phoneReferencesFreezeAtTheManilaStartEvenWhenResumedLater() {
        var instant = java.time.Instant.parse("2026-12-09T16:02:00Z");
        long id = store.startPhoneVisit(instant, AssessmentStore.SELF_ADMINISTERED);
        store.settleLocation(id, new PhilippineOrientation.Place("Philippines", "National Capital Region (NCR)",
                "Manila", "5th District of Manila", "SM City Manila"));
        store.settleLocation(id, PhilippineOrientation.Place.UNKNOWN);
        assertEquals(id, store.startPhoneVisit(instant.plusSeconds(90000), AssessmentStore.SELF_ADMINISTERED));
        String[] answers = {"sampu", "Disyembre", "2026", "Huwebes", "madaling araw", "Pilipinas",
                "N C R", "Maynila", "fifth district", "mall"};
        for (int i = 0; i < answers.length; i++) store.saveDraft(id, i, answers[i], "typed");
        var session = store.get(id);
        assertEquals(LocalDate.of(2026, 12, 10), session.day());
        assertEquals("Midnight", session.items().get(4).reference());
        assertEquals("SM City Manila", session.items().get(9).reference());
        var scores = SelfAdministeredScorer.score(session);
        for (int i = 0; i < answers.length; i++) assertEquals("orientation " + i, Integer.valueOf(1), scores.get(i));
    }

    @Test public void randomizedTasksResumeAndScoreAgainstSavedTargets() {
        var now = java.time.Instant.now();
        long id = store.startPhoneVisit(now, AssessmentStore.SELF_ADMINISTERED);
        Assessment visit = store.get(id);
        String words = visit.items().get(10).reference();
        assertEquals(words, visit.items().get(16).reference());
        assertNotEquals(visit.items().get(17).reference(), visit.items().get(18).reference());
        assertEquals(id, store.startPhoneVisit(now.plusSeconds(600), AssessmentStore.SELF_ADMINISTERED));
        assertEquals(visit.items(), store.get(id).items());
        for (int pos : new int[]{10, 16, 17, 18, 19}) {
            String key = visit.key(pos);
            var target = ExamStimuli.find(key, visit.items().get(pos).reference());
            assertNotNull(target);
            store.writeStimulus(id, pos, key, target, true);
            store.saveDraft(id, pos, target.fil(), "typed");
        }
        var marks = SelfAdministeredScorer.score(store.get(id));
        for (int pos : new int[]{10, 16, 17, 18, 19})
            assertEquals(Integer.valueOf(visit.items().get(pos).maxPoints()), marks.get(pos));
        var phrase = ExamStimuli.find("repetition", visit.items().get(19).reference());
        store.saveDraft(id, 19, phrase.en(), "typed");
        assertEquals(Integer.valueOf(0), SelfAdministeredScorer.score(store.get(id)).get(19));
    }

    @Test public void everyApprovedStimulusHasMediaAndBilingualScoring() throws Exception {
        var ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        for (var bank : List.of(ExamStimuli.WORDS, ExamStimuli.PHRASES, ExamStimuli.OBJECTS)) {
            for (var target : bank) {
                for (boolean fil : new boolean[]{false, true}) {
                    try (var fd = ctx.getAssets().openFd("maria/" + (fil ? "fil_" : "en_") + target.cue() + ".mp3")) {
                        assertTrue(fd.getLength() > 4096);
                    }
                    assertEquals(bank == ExamStimuli.WORDS ? 3 : 1,
                            target.score(target.text(fil), target.text(fil)));
                    assertEquals(0, target.score("unrelated", target.text(fil)));
                }
                if (target.isObject()) assertNotNull(ctx.getDrawable(target.photo()));
                if (bank == ExamStimuli.WORDS) {
                    String en = target.en().split(", ")[0];
                    String[] fil = target.fil().split(", ");
                    assertEquals(2, target.score(en + " " + fil[0] + " " + fil[1], target.en()));
                }
            }
        }
        assertEquals(1, ExamStimuli.OBJECTS.get(5).score("pinggan", "plate"));
    }

    @Test public void missingLocationPreservesAnswerForExaminer() {
        long id = store.startPhoneVisit(java.time.Instant.now(), AssessmentStore.SELF_ADMINISTERED);
        store.settleLocation(id, PhilippineOrientation.Place.UNKNOWN);
        for (int i = 0; i < 24; i++) {
            if (i == 9) {
                store.saveDraft(id, i, "sa mall", "ebranchformer");
                store.confirm(id, i);
            } else store.confirmNoResponse(id, i);
        }
        store.finalizeAutoScore(id, SelfAdministeredScorer.score(store.get(id)));
        var session = store.get(id);
        assertEquals(AssessmentStore.PENDING, session.status());
        assertEquals("sa mall", session.items().get(9).answer());
        assertNull(session.items().get(9).mark());
        assertFalse(store.finalizeScore(id));
    }

    @Test public void keepLegacyVisitWithDraftWhenResuming() {
        long id = store.startOrResume(day);
        store.saveDraft(id, 0, "2026", "typed");
        assertEquals(id, store.startPhoneVisit(java.time.Instant.now(), AssessmentStore.ASSISTED));
        assertFalse(store.get(id).phoneOrientation());
        assertEquals("2026", store.get(id).currentItem().answer());
        assertEquals(day, store.get(id).day());
    }

    @Test public void verifiedMapsSeparateLegislativeDistrictFromVenue() throws Exception {
        OrientationMap map=new OrientationMap(InstrumentationRegistry.getInstrumentation().getTargetContext().getAssets());
        PhilippineOrientation.Place sm=map.lookup(14.58982,120.98324,7,true);
        assertEquals("Philippines",sm.country()); assertTrue(sm.region().contains("National Capital"));
        assertEquals("manila",PhilippineOrientation.cityName(sm.city()));
        assertEquals("5th District of Manila",sm.district()); assertEquals("SM City Manila",sm.venue());
        PhilippineOrientation.Place walls=map.lookup(14.5904,120.9752,8,true);
        assertEquals("5th District of Manila",walls.district());assertEquals("Intramuros",walls.venue());
        PhilippineOrientation.Place near=map.lookup(14.58982,120.98324,160,true);
        assertEquals("",near.venue());
        PhilippineOrientation.Place approximate=map.lookup(14.58982,120.98324,1200,false);
        assertEquals("",approximate.venue());assertEquals("",approximate.district());
        PhilippineOrientation.Place cebu=map.lookup(10.3147,123.8940,15,true);
        assertEquals("Philippines",cebu.country());assertTrue(cebu.region().contains("Central Visayas"));
        assertEquals("cebu",PhilippineOrientation.cityName(cebu.city()));assertEquals("",cebu.district());
        assertEquals(PhilippineOrientation.Place.UNKNOWN,map.lookup(0,0,10,true));
    }

    private long score(LocalDate testDay, int mark) {
        long id = store.startOrResume(testDay);
        int count = store.get(id).items().size();
        for (int i = 0; i < count; i++) {
            store.saveDraft(id, i, "response " + i, "typed");
            store.confirm(id, i);
        }
        for (int i = 0; i < count; i++) store.setReviewMark(id, i, i == 0 ? mark : 0);
        assertTrue(store.finalizeScore(id));
        return id;
    }
}
