package app.neurolingua.mobile;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaMetadataRetriever;
import androidx.test.platform.app.InstrumentationRegistry;
import java.time.ZonedDateTime;
import java.util.Arrays;
import org.junit.Test;

public class PhilippineVisitTest {
    final Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();
    final ZonedDateTime start=ZonedDateTime.parse("2026-11-30T16:10Z");

    @Test public void startFreezesPhilippineTimeAndKeepsThirtyPoints() {
        try(AssessmentStore store=new AssessmentStore(ctx,null)) {
            long id=store.full.startPhilippine(start,false,false,false);
            Assessment s=store.get(id);
            assertEquals("2026-12-01",s.day().toString());
            assertEquals(30,s.items().size()); assertTrue(s.visit().welcomed());
            String[] keys={"date","month","year","weekday","daypart","country","phregion","phcity","district","venue"};
            for(int i=0;i<keys.length;i++) assertEquals(keys[i],s.items().get(i).type());
            String[] time={"1","December","2026","Tuesday","Midnight"};
            for(int i=0;i<time.length;i++) assertEquals(time[i],s.items().get(i).reference());
            assertEquals("ball",s.items().get(10).reference());assertEquals("93",s.items().get(13).reference());
            assertEquals("wristwatch",s.items().get(21).reference());assertEquals("pencil",s.items().get(22).reference());
            assertEquals(id,store.full.startPhilippine(start.plusDays(2),true,true,true));
            assertEquals(s.day(),store.get(id).day());assertEquals("Midnight",store.get(id).items().get(4).reference());
        }
        int[] hours={0,4,5,11,12,17,18,23};String[] expected={"Midnight","Midnight","Morning","Morning","Afternoon","Afternoon","Evening","Evening"};
        for(int i=0;i<hours.length;i++) assertEquals(expected[i],PhilippineOrientation.daypart(hours[i]));
    }

    @Test public void verifiedMapsSeparateLegislativeDistrictFromVenue() throws Exception {
        OrientationMap map=new OrientationMap(ctx.getAssets());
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

    @Test public void bilingualAnswersAreScopedToTheirQuestionAndVenue() {
        assertEquals((Integer)1,PhilippineOrientation.suggestion("date","25","Ika-dalawampu’t lima"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("date","31","the thirty first"));
        assertNull(PhilippineOrientation.suggestion("date","25","twenty five or twenty six"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("phregion","Region VII (Central Visayas)","Region 7"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("daypart","Midnight","Madaling araw po"));
        assertEquals((Integer)0,PhilippineOrientation.suggestion("daypart","Morning","Gabi"));
        assertNull(PhilippineOrientation.suggestion("daypart","Morning","hindi umaga"));
        assertNull(PhilippineOrientation.suggestion("daypart","Morning","umaga o gabi"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("country","Philippines","Nasa Pilipinas po tayo ngayon"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("phregion","National Capital Region (NCR)","Metro Manila"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("phcity","City of Manila","Maynila"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("district","5th District of Manila","District V"));
        assertEquals((Integer)1,PhilippineOrientation.suggestion("district","5th District of Manila","ikalimang distrito"));
        assertNull(PhilippineOrientation.suggestion("district","5th District of Manila","fifth district of Parañaque"));
        assertNull(PhilippineOrientation.suggestion("district","5th District of Manila","Intramuros"));
        for(String text:Arrays.asList("SM Manila","SM","mall","SM City Manila"))
            assertEquals((Integer)1,PhilippineOrientation.suggestion("venue","SM City Manila",text));
        assertNull(PhilippineOrientation.suggestion("venue","Intramuros","mall"));
        assertNull(PhilippineOrientation.suggestion("venue","","SM"));
    }

    @Test public void missingFixAndLateFixAreSafeAndCannotRewriteASavedReference() {
        try(AssessmentStore store=new AssessmentStore(ctx,null)) {
            long old=store.full.start(start.toLocalDate(),FullAssessmentTest.setup(false,false,false));
            long id=store.full.startPhilippine(start,true,true,false);
            assertNotEquals(old,id);assertEquals(old,store.full.parkedPilot());
            assertEquals("season",store.get(old).items().get(1).type());
            assertEquals(0,store.full.pendingLocation(old));
            assertEquals("d",store.get(id).items().get(13).reference());
            for(int i=0;i<5;i++) store.full.confirm(id,i,store.get(id).items().get(i).reference(),"typed");
            store.full.confirm(id,5,"Pilipinas","typed");
            assertNull(store.get(id).items().get(5).suggestion());
            PhilippineOrientation.Place place=new PhilippineOrientation.Place("Philippines","NCR","Manila","","");
            store.full.settleLocation(id,place);
            assertEquals((Integer)1,store.get(id).items().get(5).suggestion());
            store.full.settleLocation(id,new PhilippineOrientation.Place("Different","","","",""));
            assertEquals("Philippines",store.get(id).items().get(5).reference());
            store.full.confirm(id,6,"Metro Manila","spoken");store.full.confirm(id,7,"Maynila","spoken");
            store.full.confirm(id,8,"No response","no-response");store.full.confirm(id,9,"Nasa mall tayo","spoken");
            assertNull(store.get(id).items().get(8).suggestion());assertNull(store.get(id).items().get(9).suggestion());
            assertEquals("Nasa mall tayo",store.get(id).items().get(9).answer());
        }
    }

    @Test public void bothLanguagesPlayAllNewOrientationCues() throws Exception {
        for(String key:new String[]{"daypart","country","phregion","phcity","district","venue"}) {
            for(boolean filipino:new boolean[]{false,true}) {
                try(AssetFileDescriptor file=ctx.getAssets().openFd(ExamProtocol.cue(key).asset(filipino))) {
                    MediaMetadataRetriever audio=new MediaMetadataRetriever();
                    try {
                        audio.setDataSource(file.getFileDescriptor(),file.getStartOffset(),file.getLength());
                        long length=Long.parseLong(audio.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                        assertTrue(key+" length="+length,length>=650 && length<=18000);
                    } finally {audio.release();}
                }
            }
        }
    }

    @Test public void upgradingThePreviousPartOneDatabasePreservesTheVisitAndDraft() {
        String file="ph-upgrade-"+java.util.UUID.randomUUID()+".db";
        long old;
        try {
            try(AssessmentStore previous=new AssessmentStore(ctx,file)) {
                old=previous.full.start(FullAssessmentTest.DAY,FullAssessmentTest.setup(false,false,false));
                previous.full.welcome(old);previous.saveDraft(old,0,"Earlier visit answer","typed");
                // The only schema difference from v5 is the new per-visit capture table.
                previous.getWritableDatabase().execSQL("DROP TABLE orientation_capture");
                previous.getWritableDatabase().setVersion(5);
            }
            try(AssessmentStore upgraded=new AssessmentStore(ctx,file)) {
                assertEquals(6,upgraded.getReadableDatabase().getVersion());
                assertFalse(upgraded.full.isPhilippine(old));
                assertEquals("Earlier visit answer",upgraded.get(old).currentItem().answer());
                long fresh=upgraded.full.startPhilippine(start,false,false,false);
                assertNotEquals(old,fresh);assertEquals(old,upgraded.full.parkedPilot());
                assertEquals("season",upgraded.get(old).items().get(1).type());
                assertEquals("daypart",upgraded.get(fresh).items().get(4).type());
            }
        } finally {ctx.deleteDatabase(file);}
    }
}
