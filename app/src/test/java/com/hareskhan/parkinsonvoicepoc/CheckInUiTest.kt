package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.view.*
import android.widget.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class CheckInUiTest {
    private fun views(v:View):List<View> = listOf(v)+(if(v is ViewGroup)(0 until v.childCount).flatMap{views(v.getChildAt(it))}else emptyList())
    @Test fun settingsUseDefaultsAndClockChangesPersistOnlyOnSave(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        val prefs=a.getSharedPreferences("hourly_checkins",0);prefs.edit().clear().commit()
        HourlyCheckIns.settings(a)
        val d=ShadowAlertDialog.getLatestAlertDialog()
        val start=views(d.window!!.decorView).filterIsInstance<Button>().single{it.contentDescription=="Start time"}
        assertTrue(start.text.toString().contains("6:00"))
        assertEquals(1380,HourlyCheckIns.endMinute(a))
        start.performClick()
        val clockDialog=ShadowAlertDialog.getLatestAlertDialog()
        val all=views(clockDialog.window!!.decorView)
        assertFalse(all.any{it is DatePicker})
        val clock=all.filterIsInstance<TimePicker>().single();clock.hour=7;clock.minute=30
        clockDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        assertEquals(360,HourlyCheckIns.startMinute(a))
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        assertFalse(d.isShowing);assertEquals(450,HourlyCheckIns.startMinute(a))
        val due=prefs.getLong("next",0)
        assertTrue(due>System.currentTimeMillis())
        assertEquals(30,Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).minute)
        HourlyCheckIns.settings(a)
        val reopened=ShadowAlertDialog.getLatestAlertDialog()
        assertTrue(views(reopened.window!!.decorView).filterIsInstance<Button>().single{it.contentDescription=="Start time"}.text.toString().contains("7:30"))
    }
    @Test fun disablingCancelsCheckInAlarmAndCancelKeepsPreferences(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        val prefs=a.getSharedPreferences("hourly_checkins",0);prefs.edit().clear().commit()
        HourlyCheckIns.rebuild(a,true)
        val alarm=a.getSystemService(AlarmManager::class.java)
        HourlyCheckIns.settings(a)
        var d=ShadowAlertDialog.getLatestAlertDialog()
        views(d.window!!.decorView).filterIsInstance<Switch>().single().isChecked=false
        d.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        assertTrue(HourlyCheckIns.enabled(a))
        HourlyCheckIns.settings(a);d=ShadowAlertDialog.getLatestAlertDialog()
        views(d.window!!.decorView).filterIsInstance<Switch>().single().isChecked=false
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        assertFalse(HourlyCheckIns.enabled(a))
        assertTrue(org.robolectric.Shadows.shadowOf(alarm).scheduledAlarms.isEmpty())
    }
    @Test fun legacyConfiguredHoursKeepTheirExistingSchedule(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        a.getSharedPreferences("hourly_checkins",0).edit().clear().putInt("start",9).putInt("end",22).commit()
        assertEquals(540,HourlyCheckIns.startMinute(a));assertEquals(1260,HourlyCheckIns.endMinute(a))
    }
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun popupRendersTheTapScaleAndSkippingDoesNotWriteAnEntry(){
        val a=Robolectric.buildActivity(FeelingCheckInActivity::class.java).setup().get()
        val store=EntryStore.shared(a);val before=store.rhythmEntries().map{it.toString()}
        val root=a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2000,View.MeasureSpec.EXACTLY));root.layout(0,0,1080,2000)
        val image=android.graphics.Bitmap.createBitmap(1080,2000,android.graphics.Bitmap.Config.ARGB_8888);root.draw(android.graphics.Canvas(image))
        val dir=java.io.File("build/testscreenshots").apply{mkdirs()};java.io.File(dir,"hourly-check-in.png").outputStream().use{image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        assertTrue(views(root).any{it is FeelingScale})
        views(root).filterIsInstance<Button>().single{it.text.toString()=="Skip this check-in"}.performClick()
        assertTrue(a.isFinishing);assertEquals(before,store.rhythmEntries().map{it.toString()})
    }
    @Test fun tappingTimeOpensOnlyAClockAndPreservesTheDate(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val zone=ZoneId.systemDefault()
        val old=LocalDate.of(2026,10,24).atTime(9,15).atZone(zone);var result:Long?=null
        DateTimeControls.pickTime(a,old.toInstant().toEpochMilli()){result=it}
        val d=ShadowAlertDialog.getLatestAlertDialog();val all=views(d.window!!.decorView)
        assertTrue(all.any{it is TimePicker});assertFalse(all.any{it is DatePicker})
        val clock=all.filterIsInstance<TimePicker>().single();clock.hour=16;clock.minute=40
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val changed=Instant.ofEpochMilli(result!!).atZone(zone)
        assertEquals(old.toLocalDate(),changed.toLocalDate());assertEquals(LocalTime.of(16,40),changed.toLocalTime())
    }
    @Test fun tappingDateOpensOnlyACalendarAndPreservesTheTime(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val zone=ZoneId.systemDefault()
        val old=LocalDate.of(2026,10,24).atTime(9,15).atZone(zone);var result:Long?=null
        DateTimeControls.pickDate(a,old.toInstant().toEpochMilli()){result=it}
        val d=ShadowAlertDialog.getLatestAlertDialog() as DatePickerDialog
        assertFalse(views(d.window!!.decorView).any{it is TimePicker})
        d.datePicker.updateDate(2026,9,23);d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val changed=Instant.ofEpochMilli(result!!).atZone(zone)
        assertEquals(LocalDate.of(2026,10,23),changed.toLocalDate());assertEquals(old.toLocalTime(),changed.toLocalTime())
    }
    @Test fun checkInTapReturnsExactlyOneScoreAndCancellationReturnsNone(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get();val saved=mutableListOf<Int>();val scale=FeelingScale(a){saved.add(it)}
        scale.layout(0,0,600,1000)
        fun event(action:Int,y:Float){val e=MotionEvent.obtain(1,2,action,300f,y,0);scale.onTouchEvent(e);e.recycle()}
        event(MotionEvent.ACTION_DOWN,40f);event(MotionEvent.ACTION_CANCEL,40f);event(MotionEvent.ACTION_UP,40f);assertTrue(saved.isEmpty())
        event(MotionEvent.ACTION_DOWN,40f);event(MotionEvent.ACTION_UP,40f)
        event(MotionEvent.ACTION_DOWN,960f);event(MotionEvent.ACTION_UP,960f)
        assertEquals(listOf(100,-100),saved)
    }
}

