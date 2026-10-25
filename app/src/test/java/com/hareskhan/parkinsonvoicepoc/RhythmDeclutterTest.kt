package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.graphics.*
import android.view.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.*
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RhythmDeclutterTest {
    @Test fun oldScoresKeepTheirPrecisionAndNewCheckInsUseWholeDisplayedNumbers(){
        assertEquals("+5.5",RhythmLogic.displayScore(55));assertEquals("−1.1".replace('−','-'),RhythmLogic.displayScore(-11))
        assertEquals("+10",RhythmLogic.displayScore(100));assertEquals("-10",RhythmLogic.displayScore(-100));assertEquals("0",RhythmLogic.displayScore(0))
        assertEquals(60,RhythmLogic.quantize(56));assertEquals(-60,RhythmLogic.quantize(-56))
    }
    @Test fun pillsStayBelowAxisAndTapWithoutWritingAtBothScreenWidths(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val day=LocalDate.now().minusDays(1);val bounds=RhythmWindow.day(day)
        val doses=listOf(606,660,950).map{m->bounds.start+m*60000L to JSONObject().put("medication_name",if(m==660)"Azilect" else "Crexont")}
        val entries=listOf(60 to 80,120 to 70,606 to -20,660 to -35,780 to 10,950 to -11,1040 to 55).map{(m,s)->JSONObject().put("at_ms",bounds.start+m*60000L).put("score",s)}
        for(w in listOf(1080,1800)){
            var tapped=0;var writes=0
            val g=RhythmGraph(a,day,entries,doses,initialYaw=1.3,save={_,_->writes++},dose={_,_->tapped++})
            val h=if(w==1080)1050 else 1400;g.layout(0,0,w,h)
            val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);g.draw(Canvas(image));val dir=File("build/testscreenshots").apply{mkdirs()};File(dir,"declutter-pills-$w.png").outputStream().use{image.compress(Bitmap.CompressFormat.PNG,100,it)}
            val f=RhythmGraph::class.java.getDeclaredField("hits").apply{isAccessible=true}
            @Suppress("UNCHECKED_CAST") val hits=f.get(g) as List<Triple<PointF,Long,JSONObject>>
            assertEquals(3,hits.size)
            val scale=minOf(w/640f,h/560f);val dx=(w-640*scale)/2;val dy=(h-560*scale)/2;val p=hits.first().first
            fun event(action:Int){val e=MotionEvent.obtain(100,120,action,dx+p.x*scale,dy+p.y*scale,0);g.onTouchEvent(e);e.recycle()}
            event(MotionEvent.ACTION_DOWN);event(MotionEvent.ACTION_UP);assertEquals(1,tapped);assertEquals(0,writes)
            val labelField=RhythmGraph::class.java.getDeclaredField("doseLabels").apply{isAccessible=true}
            @Suppress("UNCHECKED_CAST") val labels=labelField.get(g) as List<Triple<RectF,Long,JSONObject>>
            val timeBox=labels.first{it.first.width()>it.first.height()}.first
            for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
                val e=MotionEvent.obtain(100,120,action,dx+timeBox.centerX()*scale,dy+timeBox.centerY()*scale,0);g.onTouchEvent(e);e.recycle()
            }
            assertEquals(2,tapped);assertEquals(0,writes)
        }
    }
}
