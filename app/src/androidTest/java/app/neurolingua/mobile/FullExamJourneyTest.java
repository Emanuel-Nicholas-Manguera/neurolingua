package app.neurolingua.mobile;

import static app.neurolingua.mobile.PhysicalVoiceTest.*;
import static app.neurolingua.mobile.PilotJourneyTest.*;
import static org.junit.Assert.*;
import android.content.Context;
import android.view.View;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Assume;
import org.junit.Test;

public class FullExamJourneyTest {
    final Context ctx=InstrumentationRegistry.getInstrumentation().getTargetContext();

    void field(ActivityScenario<MainActivity> app,String label,String value) {
        app.onActivity(a->((EditText)inDialog(v->v instanceof EditText && label.contentEquals(v.getContentDescription()),0)).setText(value));
    }
    void select(ActivityScenario<MainActivity> app,String label,int index) {
        app.onActivity(a->((Spinner)inDialog(v->v instanceof Spinner && label.contentEquals(v.getContentDescription()),0)).setSelection(index));
    }
    void press(ActivityScenario<MainActivity> app,String text) {
        app.onActivity(a->{
            View target=inDialog(v->v instanceof TextView t && t.getText().toString().equals(text),0);
            assertTrue(text,target.isEnabled());
            View row=target;
            while (row.getParent() instanceof View && !(row.getParent() instanceof ListView)) row=(View)row.getParent();
            if (row.getParent() instanceof ListView list) {
                int index=list.getPositionForView(row);
                assertTrue(text,list.performItemClick(row,index,list.getItemIdAtPosition(index)));
            } else {
                boolean handled=target.performClick();
                if(target instanceof RadioButton choice) assertTrue(text,choice.isChecked());
                else assertTrue(text,handled);
            }
        });
    }
    void snapshot(String name) {
        if (!"true".equals(InstrumentationRegistry.getArguments().getString("screenshots"))) return;
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        android.os.SystemClock.sleep(850);
        android.graphics.Bitmap capture=InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        assertNotNull(capture);
        try(java.io.FileOutputStream file=ctx.openFileOutput("mmse30-"+name+".png",Context.MODE_PRIVATE)) {
            assertTrue(capture.compress(android.graphics.Bitmap.CompressFormat.PNG,100,file));
        } catch(java.io.IOException ex) {throw new AssertionError(ex);}
        finally {capture.recycle();}
    }

    @Test public void homeToReviewedMixedScoreWithPauseAndRecreation() {
        runReviewedVisit(false);
    }

    @Test public void unfinishedThreePointVisitCanStartFullVisitAndResumeOriginalDraft() {
        runReviewedVisit(true);
    }

    private void runReviewedVisit(boolean withPilot) {
        Assume.assumeTrue(ctx.getPackageName().endsWith(".qa"));
        try(AssessmentStore store=new AssessmentStore(ctx); ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
            assertEquals("Isolated QA needs a fresh active slot",0,store.latestId(AssessmentStore.ACTIVE));
            long pilot = 0;
            String originalDraft = "Synthetic orientation draft";
            tap(app,R.id.visit_options);
            select(app,"Neo’s guidance",1);select(app,"Attention task",0);select(app,"Who gives the instructions?",0);
            app.recreate();press(app,"Save options");
            if (withPilot) {
                pilot = store.startOrResume(FullAssessmentTest.DAY);
                store.saveDraft(pilot, 0, originalDraft, "typed");
                app.recreate();
                assertEquals("Resume test", text(app, R.id.start_test));
                assertEquals("Start 30-point visit", text(app, R.id.alternate_visit));
                snapshot("legacy-start");
                tap(app, R.id.alternate_visit);
            } else {
                tap(app, R.id.start_test);
            }
            long id=store.latestId(AssessmentStore.ACTIVE);
            assertTrue(store.get(id).full());assertTrue(store.get(id).visit().welcomed());
            assertEquals(ExamProtocol.Cue.DATE.fil,text(app,R.id.prompt));
            store.full.settleLocation(id,new PhilippineOrientation.Place("Philippines","National Capital Region (NCR)","Manila","5th District of Manila","Intramuros"));
            assertEquals("Question 1 of 16", text(app, R.id.question_number));
            assertEquals(pilot, store.full.parkedPilot());
            press(app,"Magpahinga muna");assertTrue(text(app,R.id.prompt).contains("magpahinga"));
            press(app,"I-save at bumalik sa Home");tap(app,R.id.start_test);
            press(app,"Paano ako sasagot?");press(app,"OK");
            snapshot("spoken");
            for (int pos=0;pos<24;pos+=ExamProtocol.count(pos)) {
                if(pos==13) assertEquals(1,store.get(id).visit().trials());
                if(pos==10 || pos==21 || pos==22 || pos==23) press(app,"Open participant screen");
                Assessment current=store.get(id);
                assertEquals(pos,current.currentItem().position());
                if (withPilot && pos == 3) {
                    assertEquals("Question 4 of 16", text(app, R.id.question_number));
                    snapshot("fourth-question");
                }
                String answer=pos==10 || pos==18 ? "tree ball flag" : FullAssessmentTest.answer(current,pos);
                saveText(app,answer.isEmpty() ? "Examiner verified test response" : answer,false);
                if(pos==10) {app.recreate();assertEquals("tree ball flag",text(app,R.id.transcript));}
                tap(app,R.id.primary_action);
            }
            assertTrue(text(app,R.id.prompt).contains("telepono"));
            snapshot("handoff");press(app,"Ako ang tagasuri");snapshot("observer");
            clickLabel(app,"Met",0);clickLabel(app,"Unmet",1);clickLabel(app,"Met",2);press(app,"Save observation");
            press(app,"Met");press(app,"Save observation");press(app,"Unmet");press(app,"Save observation");
            press(app,"Met");press(app,"Finish visit");press(app,"Bumalik sa Home");tap(app,R.id.review);
            if (store.full.pendingIds().size()>1) {
                Assessment s=store.get(id);press(app,s.displayDate()+" · 30 points · Visit "+id);
            }
            press(app,"Apply available suggestions");
            for(Assessment.Item item:store.get(id).items()) {
                if(item.mark()==null) app.onActivity(a->{
                    RadioGroup group=(RadioGroup)inDialog(v->("mark-"+item.position()).equals(v.getTag()),0);
                    group.getChildAt(0).performClick();
                });
            }
            press(app,"Save score");
            assertEquals(28,store.get(id).score());assertEquals("28 / 30",text(app,R.id.last_score));
            app.recreate();assertEquals("28 / 30",text(app,R.id.last_score));
            tap(app,R.id.open_record);snapshot("result");
            app.onActivity(a->assertNotNull(inDialog(v->v instanceof TextView t && t.getText().toString().equals("Spoken 24/24 · Observed 4/6"),0)));
            assertTrue(HelpAnswers.reply("score",MariaLanguage.FIL,store).contains("28 sa 30"));
            if (withPilot) {
                press(app, "Close");
                assertEquals("Resume earlier 3-point visit", text(app, R.id.alternate_visit));
                tap(app, R.id.alternate_visit);
                assertEquals("Question 1 of 3", text(app, R.id.question_number));
                assertEquals(originalDraft, text(app, R.id.transcript));
                assertEquals(pilot, store.latestId(AssessmentStore.ACTIVE));
                assertEquals(FullAssessmentTest.DAY, store.get(pilot).day());
                assertEquals(28, store.get(id).score());
                snapshot("restored-pilot");
                for (int position = 0; position < 3; position++) {
                    store.saveDraft(pilot, position, "Synthetic test", "typed");
                    store.confirm(pilot, position);
                }
            }
        }
    }

    @Test public void examinerReadEnglishWithSpellingAndMissingObservationsHasNoTotal() {
        Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.qa"));
        try(AssessmentStore store=new AssessmentStore(ctx)) {
            assertEquals(0,store.latestId(AssessmentStore.ACTIVE));
            ExamProtocol.Setup s=FullAssessmentTest.setup(false,false,false);
            long id=store.full.start(FullAssessmentTest.DAY,new ExamProtocol.Setup(false,false,false,true,
                    s.season(),s.region(),s.county(),s.city(),s.site(),s.level(),s.words(),s.spellWord(),s.object1(),s.object2(),s.phrase()));
            try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
                tap(app,R.id.start_test);press(app,"I’m ready");
                for (int pos=0;pos<24;pos+=ExamProtocol.count(pos)) {
                    if(pos==13) {
                        app.onActivity(a->((Spinner)inDialog(v->v instanceof Spinner,0)).setSelection(6));
                        press(app,"Not all learned");press(app,"Continue to attention");
                        press(app,"Examiner options");press(app,"Use the spelling alternative");
                        app.onActivity(a->((EditText)inDialog(v->v instanceof EditText,0)).setText("bread"));
                        press(app,"Use spelling");
                    }
                    if(pos==18) {press(app,"Record as unassessed");continue;}
                    if(pos==10 || pos==13 || pos==21 || pos==22 || pos==23) press(app,"Open participant screen");
                    assertEquals(ExamProtocol.Cue.LISTEN.en,text(app,R.id.prompt));
                    if(pos==10) {
                        saveText(app,"river",false);
                        app.onActivity(a->assertFalse(a.findViewById(R.id.voice_action).isEnabled()));
                        tap(app,R.id.primary_action);
                    } else {
                        press(app,"Examiner options");press(app,"Participant gave no answer");press(app,"Confirm");
                    }
                }
                press(app,"I am the examiner");clickLabel(app,"Met",0);clickLabel(app,"Unmet",1);
                clickLabel(app,"Could not observe",2);press(app,"Save observation");
                for(int pos=27;pos<=29;pos++){press(app,"Met");press(app,pos==29?"Finish visit":"Save observation");}
                press(app,"Back to Home");tap(app,R.id.review);
                if(store.full.pendingIds().size()>1) press(app,store.get(id).displayDate()+" · 30 points · Visit "+id);
                press(app,"Apply available suggestions");
                app.onActivity(a->assertFalse(inDialog(v->v instanceof Button b && b.getText().toString().equals("Save score"),0).isEnabled()));
                assertTrue(store.get(id).visit().spelling());assertNull(store.get(id).items().get(26).mark());
                assertFalse(store.finalizeScore(id));
            }
        }
    }

    @Test public void existingPilotCanOpenFullSetupAndCancelWithoutChangingIt() {
        Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.qa"));
        try(AssessmentStore store=new AssessmentStore(ctx)) {
            assertEquals(0,store.latestId(AssessmentStore.ACTIVE));
            long pilot=store.startOrResume(FullAssessmentTest.DAY);
            store.saveDraft(pilot,0,"Synthetic original draft","typed");
            try(ActivityScenario<MainActivity> app=ActivityScenario.launch(MainActivity.class)) {
                assertEquals("Resume test",text(app,R.id.start_test));
                assertEquals("Start 30-point visit",text(app,R.id.alternate_visit));
                tap(app,R.id.alternate_visit);press(app,"Close");
                assertEquals(pilot,store.latestId(AssessmentStore.ACTIVE));assertEquals(0,store.full.parkedPilot());
                assertEquals("Synthetic original draft",store.get(pilot).currentItem().answer());
            } finally {
                for(int i=0;i<3;i++){store.saveDraft(pilot,i,"Synthetic test","typed");store.confirm(pilot,i);}
            }
        }
    }
    private void decodeClip(android.content.res.AssetFileDescriptor fd,String name) throws Exception {
        android.media.MediaExtractor extractor=new android.media.MediaExtractor();
        android.media.MediaCodec codec=null;
        try {
            extractor.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
            extractor.selectTrack(0);
            android.media.MediaFormat format=extractor.getTrackFormat(0);
            codec=android.media.MediaCodec.createDecoderByType(format.getString(android.media.MediaFormat.KEY_MIME));
            codec.configure(format,null,null,0);codec.start();
            android.media.MediaCodec.BufferInfo info=new android.media.MediaCodec.BufferInfo();
            long deadline=android.os.SystemClock.elapsedRealtime()+5000;
            int bytes=0; boolean sentEnd=false,receivedEnd=false,nonzero=false;
            while(!receivedEnd && android.os.SystemClock.elapsedRealtime()<deadline) {
                if(!sentEnd) {
                    int index=codec.dequeueInputBuffer(1000);
                    if(index>=0) {
                        int size=extractor.readSampleData(codec.getInputBuffer(index),0);
                        sentEnd=size<0;
                        codec.queueInputBuffer(index,0,Math.max(size,0),sentEnd?0:extractor.getSampleTime(),
                                sentEnd?android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                        if(!sentEnd)extractor.advance();
                    }
                }
                int index=codec.dequeueOutputBuffer(info,1000);
                if(index>=0) {
                    bytes+=info.size;
                    java.nio.ByteBuffer audio=codec.getOutputBuffer(index);
                    if(!nonzero && audio!=null)for(int j=info.offset;j<info.offset+info.size;j++) {
                        if(audio.get(j)!=0){nonzero=true;break;}
                    }
                    receivedEnd=(info.flags & android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    codec.releaseOutputBuffer(index,false);
                }
            }
            assertTrue(name,receivedEnd && nonzero && bytes>4096);
        } finally {if(codec!=null) codec.release();extractor.release();}
    }
    @Test public void everySelectedVoiceClipDecodesOnThisPhone() throws Exception {
        Assume.assumeTrue(ctx.getPackageName().equals("app.neurolingua.mobile.qa"));
        for (ExamProtocol.Cue cue:ExamProtocol.Cue.values()) for(boolean fil:new boolean[]{false,true}) {
            try(android.content.res.AssetFileDescriptor fd=ctx.getAssets().openFd(cue.asset(fil))) {
                android.media.MediaMetadataRetriever meta=new android.media.MediaMetadataRetriever();
                try { meta.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
                    long duration=Long.parseLong(meta.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
                    assertTrue(cue.asset(fil),duration>=650 && duration<=18000);
                } finally {meta.release();}
                decodeClip(fd,cue.asset(fil));
            }
        }
    }
}
