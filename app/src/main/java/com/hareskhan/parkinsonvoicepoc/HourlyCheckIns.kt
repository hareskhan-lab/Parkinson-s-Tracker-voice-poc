package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.content.*
import android.graphics.*
import android.os.*
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.time.*
import java.lang.ref.WeakReference
import kotlin.math.*

object HourlyCheckInPlan {
    fun awake(hour:Int,start:Int,end:Int)=hour in start until end
    fun next(now:ZonedDateTime,start:Int=8,end:Int=22):Long {
        require(start in 0..23 && end in 1..24 && start<end)
        var t=now.withMinute(0).withSecond(0).withNano(0).plusHours(1)
        repeat(50){if(awake(t.hour,start,end))return t.toInstant().toEpochMilli();t=t.plusHours(1)}
        error("No check-in time available")
    }
}
object HourlyCheckIns {
    const val CHANNEL="feeling_checkins_v1";private const val ID=2501
    var foreground=WeakReference<MainActivity>(null)
    private fun prefs(c:Context)=c.getSharedPreferences("hourly_checkins",Context.MODE_PRIVATE)
    fun enabled(c:Context)=prefs(c).getBoolean("enabled",true)
    private fun pending(c:Context)=PendingIntent.getBroadcast(c,ID,Intent(c,CheckInReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun channel(c:Context){c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,"Hourly feeling check-ins",NotificationManager.IMPORTANCE_HIGH).apply{description="A gentle reminder to record how you feel";lockscreenVisibility=Notification.VISIBILITY_PRIVATE})}
    @Synchronized fun rebuild(c:Context,reset:Boolean=false){
        val p=prefs(c);val am=c.getSystemService(AlarmManager::class.java);am.cancel(pending(c));channel(c)
        if(!enabled(c)){recorded(c);return}
        val now=ZonedDateTime.now();val ms=now.toInstant().toEpochMilli();val start=p.getInt("start",8);val end=p.getInt("end",22)
        var due=if(reset)0 else p.getLong("next",0)
        if(due==0L || due<ms-3600000L || !HourlyCheckInPlan.awake(Instant.ofEpochMilli(due).atZone(now.zone).hour,start,end))due=HourlyCheckInPlan.next(now,start,end)
        p.edit().putLong("next",due).apply()
        try{if(Build.VERSION.SDK_INT<31 || am.canScheduleExactAlarms())am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,maxOf(ms+1000,due),pending(c))else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,maxOf(ms+1000,due),pending(c))}catch(_:SecurityException){am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,maxOf(ms+1000,due),pending(c))}
    }
    fun open(a:Activity){a.startActivity(Intent(a,FeelingCheckInActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
    @Synchronized fun deliver(c:Context){
        if(!enabled(c))return
        val p=prefs(c);val now=ZonedDateTime.now();val ms=now.toInstant().toEpochMilli();val due=p.getLong("next",0)
        if(due==0L || due>ms+1000)return
        p.edit().putLong("next",HourlyCheckInPlan.next(now,p.getInt("start",8),p.getInt("end",22))).apply()
        val awake=HourlyCheckInPlan.awake(now.hour,p.getInt("start",8),p.getInt("end",22))
        val already=try{EntryStore.shared(c).rhythmEntries().any{it.getLong("at_ms") in due..ms}}catch(_:Exception){true}
        if(awake && !already && ms-due<3600000L){
            val a=foreground.get()
            if(a!=null && !a.isFinishing && a.canPromptCheckIn())open(a)
            else {
                channel(c)
                val content=PendingIntent.getActivity(c,ID,Intent(c,FeelingCheckInActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val n=Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_edit).setContentTitle("How are you feeling?").setContentText("Tap to record from +10 to −10.").setContentIntent(content).setAutoCancel(true).setTimeoutAfter(3600000).setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PRIVATE).build()
                try{c.getSystemService(NotificationManager::class.java).notify(ID,n)}catch(_:SecurityException){}
            }
        }
        rebuild(c)
    }
    fun recorded(c:Context){c.getSystemService(NotificationManager::class.java).cancel(ID)}
    fun settings(a:Activity){
        val p=prefs(a);val body=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(24,16,24,16)}
        val toggle=Switch(a).apply{text="Hourly feeling check-ins";isChecked=enabled(a)};body.addView(toggle)
        body.addView(TextView(a).apply{text="Every hour during these local hours. While the app is open, the scale pops up. In the background, tap the notification. Exact delivery depends on notification and alarm access. Quiet hours do not create chart entries."})
        fun hour(label:String,min:Int,max:Int,value:Int):NumberPicker {body.addView(TextView(a).apply{text=label});return NumberPicker(a).apply{minValue=min;maxValue=max;this.value=value;descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS;body.addView(this)}}
        val start=hour("Start hour (24-hour clock)",0,23,p.getInt("start",8));val end=hour("Quiet hours start",1,24,p.getInt("end",22))
        val d=AlertDialog.Builder(a).setTitle("Feeling check-ins").setView(ScrollView(a).apply{addView(body)}).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create()
        d.setOnShowListener{d.getButton(-1).setOnClickListener{if(start.value>=end.value){Toast.makeText(a,"End hour must be later than start hour",Toast.LENGTH_LONG).show()}else{p.edit().putBoolean("enabled",toggle.isChecked).putInt("start",start.value).putInt("end",end.value).apply();rebuild(a,true);d.dismiss()}}};d.show()
    }
}
class CheckInReceiver:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){try{HourlyCheckIns.deliver(c)}catch(_:Exception){}}}
class FeelingCheckInActivity:Activity(){
    private var saving=false
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        window.statusBarColor=Look.bg; window.navigationBarColor=Look.bg
        val pad=Look.pagePad(this)
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(pad,Look.dp(this@FeelingCheckInActivity,24),pad,Look.dp(this@FeelingCheckInActivity,28));setBackgroundColor(Look.bg)}
        body.addView(Look.label(this,"How are you feeling?",28f,bold=true))
        body.addView(Look.label(this,"Tap a level to save it now. +10 = my best · 0 = neutral · −10 = worst OFF.",17f,Look.muted).apply{setPadding(0,Look.dp(this@FeelingCheckInActivity,8),0,Look.dp(this@FeelingCheckInActivity,8))})
        body.addView(FeelingScale(this){save(it)},LinearLayout.LayoutParams(-1,(360*resources.displayMetrics.density).toInt()))
        body.addView(Look.button(this,"Choose exact score",Look.panel,Look.TAP,19f){
            val n=NumberPicker(this@FeelingCheckInActivity).apply{minValue=0;maxValue=20;value=10;displayedValues=(-10..10).map{RhythmLogic.signed(it)}.toTypedArray();descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS}
            AlertDialog.Builder(this@FeelingCheckInActivity).setTitle("Feeling score").setView(n).setPositiveButton("Record"){_,_->save((n.value-10)*10)}.setNegativeButton("Cancel",null).show()
        }.apply{contentDescription="Choose exact score"})
        body.addView(Look.button(this,"Skip this check-in",Look.panel,Look.TAP,19f){finish()}.apply{contentDescription="Skip this check-in. Nothing is saved."})
        setContentView(ScrollView(this).apply{setBackgroundColor(Look.bg);isFillViewport=true;addView(body)})
    }
    private fun save(score:Int){if(saving||!TapGate.allowLog("feeling-save"))return;saving=true;try{EntryStore.shared(this).saveRhythm(JSONObject().put("score",score).put("at_ms",System.currentTimeMillis()));TapGate.lockLogging();Toast.makeText(this,"Recorded ${RhythmLogic.displayScore(score)}",Toast.LENGTH_SHORT).show();finish()}catch(_:Exception){saving=false;AlertDialog.Builder(this).setMessage("Could not save your check-in. Please try again.").setPositiveButton("OK",null).show()}}
}
class FeelingScale(c:Context,private val save:(Int)->Unit):View(c){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG);private var selected:Int?=null;private var touching=false
    init{isClickable=true;contentDescription="Feeling scale. Tap high for +10, middle for 0, low for −10. Exact score button is below."}
    private fun score(y:Float)=RhythmLogic.quantize(((.5f-(y-40)/(height-80).coerceAtLeast(1))*200).roundToInt())
    override fun onDraw(c:Canvas){super.onDraw(c);val x=width*.65f;p.strokeWidth=30f;p.strokeCap=Paint.Cap.ROUND;p.shader=LinearGradient(0f,40f,0f,height-40f,intArrayOf(Color.rgb(30,216,189),Color.rgb(245,191,89),Color.rgb(244,99,104)),null,Shader.TileMode.CLAMP);c.drawLine(x,40f,x,height-40f,p);p.shader=null;p.textSize=20*resources.displayMetrics.scaledDensity;p.color=Color.WHITE
        for(s in 100 downTo -100 step 20){val y=40+(100-s)/200f*(height-80);c.drawText(RhythmLogic.displayScore(s),16f,y+8,p);p.strokeWidth=2f;c.drawLine(x-24,y,x+24,y,p)}
        selected?.let{s->val y=40+(100-s)/200f*(height-80);p.color=Color.WHITE;c.drawCircle(x,y,19f,p)}
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{when(e.actionMasked){MotionEvent.ACTION_DOWN->{touching=true;parent?.requestDisallowInterceptTouchEvent(true);selected=score(e.y);invalidate();return true};MotionEvent.ACTION_POINTER_DOWN->{touching=false;selected=null;invalidate();return true};MotionEvent.ACTION_MOVE->{if(!touching)return true;parent?.requestDisallowInterceptTouchEvent(true);selected=score(e.y);invalidate();return true};MotionEvent.ACTION_UP->{parent?.requestDisallowInterceptTouchEvent(false);if(!touching)return true;touching=false;val s=score(e.y);Look.haptic(this);performClick();save(s);return true};MotionEvent.ACTION_CANCEL->{touching=false;parent?.requestDisallowInterceptTouchEvent(false);selected=null;invalidate();return true}};return true}
    override fun performClick():Boolean{super.performClick();return true}
}
