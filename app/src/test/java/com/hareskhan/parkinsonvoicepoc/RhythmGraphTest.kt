package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RhythmGraphTest{
    @Test fun missingIntervalsRenderDottedAtPhoneAndUnfoldedSizesWithoutWriting(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        val day=LocalDate.now().minusDays(1);val bounds=RhythmWindow.day(day)
        val entries=listOf(30 to 60,60 to 10,420 to -40,450 to 65,780 to 40).map{(minute,score)->JSONObject().put("id","gap-$minute").put("at_ms",bounds.start+minute*60000L).put("score",score)}
        val before=entries.map{it.toString()};var writes=0
        render(RhythmGraph(a,day,entries,emptyList(),save={_,_->writes++}),"cylinder-dotted-gaps-phone")
        render(RhythmGraph(a,day,entries,emptyList(),initialYaw=1.1,save={_,_->writes++}),"cylinder-dotted-gaps-unfolded",1800,1400)
        assertEquals(0,writes);assertEquals(before,entries.map{it.toString()})
    }
    @Test fun transparentGreenAndRedFilmsRenderWithoutAddingReports(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val day=LocalDate.now().minusDays(1);var saves=0
        val bitmap=render(RhythmGraph(a,day,emptyList(),emptyList(),save={_,_->saves++}),"cylinder-split-film-phone")
        fun colored(top:Int,bottom:Int,green:Boolean):Int{var count=0
            for(y in top until bottom)for(x in 300 until 800){val c=bitmap.getPixel(x,y);val r=android.graphics.Color.red(c);val g=android.graphics.Color.green(c);val b=android.graphics.Color.blue(c)
                if(r<100 && g<100 && b<100 && (if(green)g>r+2 && g>b else r>g+2 && r>b))count++
            };return count
        }
        assertTrue("Upper green film is missing",colored(220,440,true)>2000)
        assertTrue("Lower red film is missing",colored(540,750,false)>2000)
        render(RhythmGraph(a,day,emptyList(),emptyList(),initialYaw=1.2,save={_,_->saves++}),"cylinder-split-film-unfolded",1800,1400)
        assertEquals(0,saves)
    }
    @Test fun homeAssistantControlsStartStopAndGuardDuplicateTaps(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();var running=false;var starts=0;var stops=0
        val ui=TrackerUi(a,EntryStore.shared(a),{starts++;running=true},{stops++;running=false},{running},{},{},homeTalk={starts++;running=true})
        fun all(v:View):List<View> = listOf(v)+(if(v is ViewGroup)(0 until v.childCount).flatMap{all(v.getChildAt(it))}else emptyList())
        fun button(title:String)=all(a.window.decorView).filterIsInstance<android.widget.Button>().single{it.text.toString()==title}
        assertTrue(button("Start assistant").isEnabled);assertFalse(button("Stop assistant").isEnabled)
        button("Start assistant").performClick();button("Start assistant").performClick()
        assertEquals(1,starts);assertTrue(running);assertEquals("Home",ui.screen)
        assertFalse(button("Start assistant").isEnabled);assertTrue(button("Stop assistant").isEnabled)
        render(a.window.decorView,"home-assistant-running",1080,2400)
        button("Stop assistant").performClick();button("Stop assistant").performClick()
        assertEquals(1,stops);assertFalse(running);assertTrue(button("Start assistant").isEnabled)
        render(a.window.decorView,"home-assistant-stopped",1080,2400)
    }
    private fun render(view:View,name:String,width:Int=1080,height:Int=880):Bitmap{
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height)
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap))
        val dir=File("build/testscreenshots").apply{mkdirs()}
        File(dir,"$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        return bitmap
    }
    private fun event(view:View,action:Int,x:Float,y:Float,time:Long=100){val e=MotionEvent.obtain(100,time,action,x,y,0);view.onTouchEvent(e);e.recycle()}
    @Test fun rotationCancellationAndPastDaysNeverSave(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();var writes=0
        val graph=RhythmGraph(a,LocalDate.now(),emptyList(),emptyList(),save={_,_->writes++})
        render(graph,"cylinder-empty")
        event(graph,MotionEvent.ACTION_DOWN,500f,420f);event(graph,MotionEvent.ACTION_MOVE,700f,420f,150);event(graph,MotionEvent.ACTION_UP,700f,420f,200)
        assertEquals(0,writes)
        event(graph,MotionEvent.ACTION_DOWN,500f,420f);event(graph,MotionEvent.ACTION_MOVE,500f,200f,250);event(graph,MotionEvent.ACTION_CANCEL,500f,200f,300);event(graph,MotionEvent.ACTION_UP,500f,200f,350)
        assertEquals(0,writes)
        val past=RhythmGraph(a,LocalDate.now().minusDays(1),emptyList(),emptyList(),save={_,_->writes++})
        render(past,"cylinder-past-empty")
        event(past,MotionEvent.ACTION_DOWN,500f,420f);event(past,MotionEvent.ACTION_MOVE,500f,200f,400);event(past,MotionEvent.ACTION_UP,500f,200f,450)
        assertEquals(0,writes)
    }
    @Test fun verticalGestureRecordsOneTimestampedReport(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val saved=mutableListOf<Pair<Int,Long>>()
        val graph=RhythmGraph(a,LocalDate.now(),emptyList(),emptyList(),save={score,at->saved.add(score to at)})
        render(graph,"cylinder-input")
        val before=System.currentTimeMillis()
        event(graph,MotionEvent.ACTION_DOWN,500f,500f);event(graph,MotionEvent.ACTION_MOVE,500f,300f,150);event(graph,MotionEvent.ACTION_UP,500f,300f,200)
        assertEquals(1,saved.size);assertTrue(saved.single().first in -100..100);assertTrue(saved.single().second>=before)
    }
    @Test fun nativeCylinderRendersSixDoseDayAndFocusAtBothWidths(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val day=LocalDate.now().minusDays(1);val bounds=RhythmWindow.day(day)
        val doses=(0..5).map{i->bounds.start+(6+i*3)*3600000L to JSONObject().put("profile_id","levodopa").put("medication_name","Carbidopa / levodopa").put("dose","Reported dose")}
        val entries=(0..42).map{i->
            val ms=bounds.start+(60+i*30)*60000L
            val score=listOf(-40,-10,20,65,100,80,45,10,-20)[i%9]
            JSONObject().put("id","sample$i").put("at_ms",ms).put("score",score)
        }
        render(RhythmGraph(a,day,entries,doses),"cylinder-six-doses-phone")
        render(RhythmGraph(a,day,entries,doses),"cylinder-six-doses-unfolded",1800,1400)
        val focused=RhythmWindows.betweenDoses(doses).last().window
        render(RhythmGraph(a,day,entries,doses,focused),"cylinder-dose-5-to-6")
    }
    @Test fun pastDayAndWindowSurviveScreenRecreation(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val store=EntryStore.shared(a)
        val day=LocalDate.now().minusDays(1);val full=RhythmWindow.day(day);val focus=full.zoom(4.0,full)
        val original=android.os.Bundle().apply{putString("rhythm_day",day.toString());putLong("rhythm_start",focus.start);putLong("rhythm_end",focus.end);putDouble("rhythm_yaw",1.25)}
        val first=RhythmUi(a,store);first.restoreState(original);val saved=android.os.Bundle();first.saveState(saved)
        val second=RhythmUi(a,store);second.restoreState(saved);val restored=android.os.Bundle();second.saveState(restored)
        assertEquals(day.toString(),restored.getString("rhythm_day"));assertEquals(focus.start,restored.getLong("rhythm_start"));assertEquals(focus.end,restored.getLong("rhythm_end"));assertEquals(1.25,restored.getDouble("rhythm_yaw"),0.0001)
        val invalid=android.os.Bundle(original).apply{putLong("rhythm_end",full.end+1)};second.restoreState(invalid);second.saveState(restored)
        assertEquals(LocalDate.now().toString(),restored.getString("rhythm_day"))
    }
    @Test fun teslaMenuAndSeparatedSectionsRenderWithoutBottomBar(){
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        val store=EntryStore.shared(a)
        val ui=TrackerUi(a,store,{},{},{false},{},{})
        fun all(v:View):List<View> = listOf(v)+(if(v is ViewGroup)(0 until v.childCount).flatMap{all(v.getChildAt(it))}else emptyList())
        render(a.window.decorView,"tesla-home",1080,2400)
        val views=all(a.window.decorView)
        for(label in listOf("My daily rhythm","Medications","Activity","Meals","Sleep","Watches & health","MyChart medications")){
            assertTrue("Missing $label",views.filterIsInstance<android.widget.TextView>().any{it.text.toString()==label})
        }
        assertFalse(views.filterIsInstance<android.widget.Button>().any{it.text.toString() in listOf("Home","Meds","Day","History","Voice")})
        for(screen in listOf("My daily rhythm","Activity","Meals","Sleep","Watches & health","MyChart medications")){
            ui.screen=screen;ui.render();render(a.window.decorView,"screen-${screen.substringBefore(' ').lowercase()}",1080,2400)
        }
    }
}

