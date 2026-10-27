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
    const val DEFAULT_START = 6 * 60
    const val DEFAULT_END = 23 * 60
    fun awake(minute:Int,start:Int,end:Int)=minute in start..end
    fun next(now:ZonedDateTime,start:Int=DEFAULT_START,end:Int=DEFAULT_END):Long {
        require(start in 0..1439 && end in start..1439)
        var t=now.withSecond(0).withNano(0).plusMinutes(1)
        // Walk instants so daylight-saving gaps and repeated hours remain valid.
        repeat(3*1440){
            val minute=t.hour*60+t.minute
            if(awake(minute,start,end) && (minute-start)%60==0)return t.toInstant().toEpochMilli()
            t=t.plusMinutes(1)
        }
        error("No check-in time available")
    }
}
object HourlyCheckIns {
    const val CHANNEL="feeling_checkins_v1";private const val ID=2501
    var foreground=WeakReference<MainActivity>(null)
    private fun prefs(c:Context)=c.getSharedPreferences("hourly_checkins",Context.MODE_PRIVATE)
    fun enabled(c:Context)=prefs(c).getBoolean("enabled",true)
    // Preserve previously configured windows; the old end hour was exclusive.
    fun startMinute(c:Context)=prefs(c).let{p->p.getInt("start_minute",if(p.contains("start"))p.getInt("start",6)*60 else HourlyCheckInPlan.DEFAULT_START)}
    fun endMinute(c:Context)=prefs(c).let{p->p.getInt("end_minute",if(p.contains("end"))(p.getInt("end",24)-1)*60 else HourlyCheckInPlan.DEFAULT_END)}
    private fun pending(c:Context)=PendingIntent.getBroadcast(c,ID,Intent(c,CheckInReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun channel(c:Context){c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,"Hourly feeling check-ins",NotificationManager.IMPORTANCE_HIGH).apply{description="A gentle reminder to record how you feel";lockscreenVisibility=Notification.VISIBILITY_PRIVATE})}
    @Synchronized fun rebuild(c:Context,reset:Boolean=false){
        val p=prefs(c);val am=c.getSystemService(AlarmManager::class.java);am.cancel(pending(c));channel(c)
        if(!enabled(c)){recorded(c);return}
        val now=ZonedDateTime.now();val ms=now.toInstant().toEpochMilli();val start=startMinute(c);val end=endMinute(c)
        var due=if(reset)0 else p.getLong("next",0)
        if(due==0L || due<ms-3600000L || !Instant.ofEpochMilli(due).atZone(now.zone).let{HourlyCheckInPlan.awake(it.hour*60+it.minute,start,end)})due=HourlyCheckInPlan.next(now,start,end)
        p.edit().putLong("next",due).apply()
        try{if(Build.VERSION.SDK_INT<31 || am.canScheduleExactAlarms())am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,maxOf(ms+1000,due),pending(c))else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,maxOf(ms+1000,due),pending(c))}catch(_:SecurityException){am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,maxOf(ms+1000,due),pending(c))}
    }
    fun open(a:Activity){a.startActivity(Intent(a,FeelingCheckInActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))}
    @Synchronized fun deliver(c:Context){
        if(!enabled(c))return
        val p=prefs(c);val now=ZonedDateTime.now();val ms=now.toInstant().toEpochMilli();val due=p.getLong("next",0)
        if(due==0L || due>ms+1000)return
        p.edit().putLong("next",HourlyCheckInPlan.next(now,startMinute(c),endMinute(c))).apply()
        val awake=HourlyCheckInPlan.awake(now.hour*60+now.minute,startMinute(c),endMinute(c))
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
        body.addView(TextView(a).apply{text="Check in every hour from your start time through your end time, in local time. No check-ins outside this window. Medication and meal reminders have their own schedules."})
        var start=startMinute(a);var end=endMinute(a)
        val summary=TextView(a)
        fun time(value:Int)=LocalTime.of(value/60,value%60).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
        fun refresh(){summary.text="Every hour from ${time(start)} through ${time(end)}. The end time is included when it falls on your hourly schedule."}
        fun timeButton(label:String,value:()->Int,chosen:(Int)->Unit):Button {
            return Button(a).apply{
                isAllCaps=false;contentDescription=label
                fun update(){text="$label: ${time(value())}"}
                update()
                setOnClickListener{
                    val ms=LocalDate.now().atStartOfDay(ZoneId.systemDefault()).withHour(value()/60).withMinute(value()%60).toInstant().toEpochMilli()
                    DateTimeControls.pickTime(a,ms){picked->
                        val t=Instant.ofEpochMilli(picked).atZone(ZoneId.systemDefault())
                        chosen(t.hour*60+t.minute);update();refresh()
                    }
                }
                body.addView(this)
            }
        }
        val startButton=timeButton("Start time",{start}){start=it}
        val endButton=timeButton("End time",{end}){end=it}
        body.addView(summary);refresh()
        fun updateEnabled(){startButton.isEnabled=toggle.isChecked;endButton.isEnabled=toggle.isChecked}
        toggle.setOnCheckedChangeListener{_,_->updateEnabled()};updateEnabled()
        val d=AlertDialog.Builder(a).setTitle("Hourly check-ins").setView(ScrollView(a).apply{addView(body)}).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create()
        d.setOnShowListener{d.getButton(-1).setOnClickListener{
            if(start>end){Toast.makeText(a,"End time must be at or after start time",Toast.LENGTH_LONG).show()}
            else{
                p.edit().putBoolean("enabled",toggle.isChecked).putInt("start_minute",start).putInt("end_minute",end).apply()
                recorded(a);rebuild(a,true);d.dismiss()
                Toast.makeText(a,"Check-in settings saved",Toast.LENGTH_SHORT).show()
            }
        }};d.show()
    }
}
class CheckInReceiver:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){try{HourlyCheckIns.deliver(c)}catch(_:Exception){}}}
class FeelingCheckInActivity:Activity(){
    private var saving=false
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,16,24,16)}
        body.addView(TextView(this).apply{text="How are you feeling?";textSize=25f})
        body.addView(TextView(this).apply{text="Tap a level to save it now. +10 = my best · 0 = neutral · −10 = worst OFF.";textSize=16f})
        body.addView(FeelingScale(this){save(it)},LinearLayout.LayoutParams(-1,(360*resources.displayMetrics.density).toInt()))
        body.addView(Button(this).apply{text="Choose exact score";isAllCaps=false;setOnClickListener{val n=NumberPicker(this@FeelingCheckInActivity).apply{minValue=0;maxValue=20;value=10;displayedValues=(-10..10).map{RhythmLogic.signed(it)}.toTypedArray();descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS};AlertDialog.Builder(this@FeelingCheckInActivity).setTitle("Feeling score").setView(n).setPositiveButton("Record"){_,_->save((n.value-10)*10)}.setNegativeButton("Cancel",null).show()}})
        body.addView(Button(this).apply{text="Skip this check-in";isAllCaps=false;setOnClickListener{finish()}})
        setContentView(ScrollView(this).apply{addView(body)})
    }
    private fun save(score:Int){if(saving)return;saving=true;try{EntryStore.shared(this).saveRhythm(JSONObject().put("score",score).put("at_ms",System.currentTimeMillis()));Toast.makeText(this,"Recorded ${RhythmLogic.displayScore(score)}",Toast.LENGTH_SHORT).show();finish()}catch(_:Exception){saving=false;AlertDialog.Builder(this).setMessage("Could not save your check-in. Please try again.").setPositiveButton("OK",null).show()}}
}
class FeelingScale(c:Context,private val save:(Int)->Unit):View(c){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG);private var selected:Int?=null;private var touching=false
    init{isClickable=true;contentDescription="Feeling scale. Tap high for +10, middle for 0, low for −10. Exact score button is below."}
    private fun score(y:Float)=RhythmLogic.quantize(((.5f-(y-40)/(height-80).coerceAtLeast(1))*200).roundToInt())
    override fun onDraw(c:Canvas){super.onDraw(c);val x=width*.65f;p.strokeWidth=30f;p.strokeCap=Paint.Cap.ROUND;p.shader=LinearGradient(0f,40f,0f,height-40f,intArrayOf(Color.rgb(30,216,189),Color.rgb(245,191,89),Color.rgb(244,99,104)),null,Shader.TileMode.CLAMP);c.drawLine(x,40f,x,height-40f,p);p.shader=null;p.textSize=20*resources.displayMetrics.scaledDensity;p.color=Color.WHITE
        for(s in 100 downTo -100 step 20){val y=40+(100-s)/200f*(height-80);c.drawText(RhythmLogic.displayScore(s),16f,y+8,p);p.strokeWidth=2f;c.drawLine(x-24,y,x+24,y,p)}
        selected?.let{s->val y=40+(100-s)/200f*(height-80);p.color=Color.WHITE;c.drawCircle(x,y,19f,p)}
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{when(e.actionMasked){MotionEvent.ACTION_DOWN->{touching=true;parent?.requestDisallowInterceptTouchEvent(true);selected=score(e.y);invalidate();return true};MotionEvent.ACTION_POINTER_DOWN->{touching=false;selected=null;invalidate();return true};MotionEvent.ACTION_MOVE->{if(!touching)return true;parent?.requestDisallowInterceptTouchEvent(true);selected=score(e.y);invalidate();return true};MotionEvent.ACTION_UP->{parent?.requestDisallowInterceptTouchEvent(false);if(!touching)return true;touching=false;val s=score(e.y);performClick();save(s);return true};MotionEvent.ACTION_CANCEL->{touching=false;parent?.requestDisallowInterceptTouchEvent(false);selected=null;invalidate();return true}};return true}
    override fun performClick():Boolean{super.performClick();return true}
}

