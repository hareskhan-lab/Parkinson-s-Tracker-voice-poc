package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.time.*

class DailyUi(private val a:Activity,private val store:EntryStore,private val redraw:()->Unit){
    private val white=Color.rgb(245,246,247);private val muted=Color.rgb(157,163,170)
    private fun text(s:String,size:Float=17f)=TextView(a).apply{text=s;textSize=size;setTextColor(white);setPadding(12,12,12,12)}
    private fun button(s:String,f:()->Unit)=Button(a).apply{
        val density=a.resources.displayMetrics.density
        text=s;isAllCaps=false;textSize=18f;minimumHeight=(64*density).toInt();setTextColor(white)
        gravity=android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
        setPadding((16*density).toInt(),(12*density).toInt(),(16*density).toInt(),(12*density).toInt())
        background=android.graphics.drawable.GradientDrawable().apply{setColor(Color.rgb(34,37,41));cornerRadius=8*density}
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=(10*density).toInt()}
        setOnClickListener{f()}
    }
    private fun error(e:Exception){AlertDialog.Builder(a).setTitle("Please review").setMessage(e.message).setPositiveButton("OK",null).show()}
    private fun save(e:JSONObject){try{store.saveDaily(e);redraw()}catch(ex:Exception){error(ex)}}
    fun render(body:LinearLayout, kind:String?=null){
        body.addView(text(when(kind){"activity"->"Activity";"meal"->"Meals";"sleep"->"Sleep";else->"Activity, sleep & meals"},25f))
        body.addView(text("Tap to start, finish, or record earlier times. Records stay encrypted on this phone."))
        if(kind==null || kind=="activity") body.addView(button("Start activity"){chooseActivity()})
        if(kind==null || kind=="sleep") body.addView(button("Going to sleep"){chooseSleep()})
        if(kind==null || kind=="meal") body.addView(button("Log a meal"){meal()})
        if(kind!="meal")body.addView(button("Record earlier entry"){
            fun earlier(k:String){edit(JSONObject().put("kind",k).put("label",if(k=="activity")"Workout"else"Sleep").put("start_ms",System.currentTimeMillis()).put("end_ms",System.currentTimeMillis()))}
            if(kind!=null)earlier(kind)else AlertDialog.Builder(a).setTitle("What would you like to record?").setItems(arrayOf("Activity","Sleep / nap")){_,i->earlier(if(i==0)"activity"else"sleep")}.show()
        })
        val visible=store.dailyLogs().filter{kind==null || it.optString("kind")==kind}
        body.addView(text("Your records",22f))
        if(visible.isEmpty())body.addView(text("No records in this section yet."))
        for(e in visible){
            body.addView(button(e.getString("label")+"\n"+DailyLogic.summary(e)){edit(e)})
            if(e.optString("kind")!="meal"&&!e.has("end_ms"))body.addView(button(if(e.getString("kind")=="sleep")"Woke up · finish ${e.getString("label")}"else"Finish ${e.getString("label")}"){save(JSONObject(e.toString()).put("end_ms",System.currentTimeMillis()))})
        }
    }
    private fun chooseActivity(){val names=arrayOf("Workout","Walking","Cycling","Stretching","Physical therapy","Swimming","Other activity");AlertDialog.Builder(a).setTitle("Start which activity?").setItems(names){_,i->start("activity",names[i])}.show()}
    private fun chooseSleep(){AlertDialog.Builder(a).setTitle("Record sleep").setItems(arrayOf("Night sleep","Nap")){_,i->start("sleep",if(i==0)"Night sleep"else"Nap")}.show()}
    private fun start(kind:String,label:String){
        if(store.dailyLogs().any{it.optString("kind")==kind&&!it.has("end_ms")}){AlertDialog.Builder(a).setTitle("An entry is already running").setMessage("Finish the current ${if(kind=="sleep")"sleep"else"activity"} entry, or edit its times first.").setPositiveButton("OK",null).show();return}
        save(JSONObject().put("kind",kind).put("label",label).put("start_ms",System.currentTimeMillis()))
    }
    private fun meal(){val names=arrayOf("Breakfast","Lunch","Dinner","Snack","Other meal");AlertDialog.Builder(a).setTitle("Which meal?").setItems(names){_,i->edit(JSONObject().put("kind","meal").put("label",names[i]).put("start_ms",System.currentTimeMillis()).put("protein","Protein not recorded"))}.show()}
    fun review(e:JSONObject){edit(e)}
    private fun edit(original:JSONObject){
        val e=JSONObject(original.toString());val body=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(20,12,20,12)}
        val d=AlertDialog.Builder(a).setTitle(e.getString("label")).setView(ScrollView(a).apply{addView(body)}).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create()
        fun render(){
            body.removeAllViews()
            DateTimeControls.add(a,body,if(e.getString("kind")=="meal")"Meal"else"Start",e.getLong("start_ms")){e.put("start_ms",it)}
            if(e.getString("kind")!="meal"){
                if(e.has("end_ms"))DateTimeControls.add(a,body,"End",e.getLong("end_ms")){e.put("end_ms",it)} else body.addView(button("End time: in progress"){pickTime(System.currentTimeMillis()){e.put("end_ms",it);render()}})
                if(!e.has("end_ms"))body.addView(button("Finish now"){e.put("end_ms",System.currentTimeMillis());render()})
            }else{
                body.addView(text("Food categories (optional)",20f))
                val foods=e.optJSONArray("foods")?.let{r->(0 until r.length()).map{r.getString(it)}}?:emptyList()
                for(food in listOf("Meat / fish","Eggs / dairy","Beans / nuts","Grains","Fruit / vegetables","Other food"))body.addView(button((if(food in foods)"✓ "else"")+food){e.put("foods",org.json.JSONArray(if(food in foods)foods-food else foods+food));render()})
                body.addView(text("Protein (optional)",20f))
                for(s in listOf("Protein not recorded","No protein reported","Contains protein"))body.addView(button((if(e.optString("protein")==s)"✓ "else"")+s){e.put("protein",s);e.remove("protein_g");render()})
                body.addView(button(if(e.has("protein_g"))"Protein: ${e.getInt("protein_g")} g"else"Add protein grams"){val n=NumberPicker(a).apply{minValue=0;maxValue=300;value=e.optInt("protein_g",0);descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS};AlertDialog.Builder(a).setTitle("Grams of protein in this meal").setView(n).setPositiveButton("Use grams"){_,_->e.put("protein_g",n.value).put("protein",if(n.value==0)"No protein reported"else"Contains protein");render()}.setNegativeButton("Cancel",null).show()})
                body.addView(text("Use your own estimate or food label. The app does not infer protein from the meal name."))
            }
        }
        d.setOnShowListener{d.getButton(-1).setOnClickListener{try{store.saveDaily(e);d.dismiss();redraw()}catch(ex:Exception){error(ex)}}};render();d.show()
    }
    fun pickTime(ms:Long,chosen:(Long)->Unit)=DateTimeControls.pickTime(a,ms,chosen)
    fun pickDate(ms:Long,chosen:(Long)->Unit)=DateTimeControls.pickDate(a,ms,chosen)
    fun reminders(){
        val body=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(20,12,20,12)}
        val d=AlertDialog.Builder(a).setTitle("Reminders").setView(ScrollView(a).apply{addView(body)}).setPositiveButton("Done",null).create()
        body.addView(text("Notification permission: "+if(ReminderEngine.allowed(a))"allowed"else"off"))
        body.addView(text("Alarms & reminders access: "+if(ReminderEngine.exact(a))"allowed"else"off"))
        body.addView(text("Enable both permissions for scheduled alerts. Alarm volume, Do Not Disturb and notification channel settings control sound and visibility."))
        body.addView(button("Allow notifications"){
            if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),22)
            else a.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,a.packageName));d.dismiss()
        })
        body.addView(button("Open notification settings"){a.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,a.packageName));d.dismiss()})
        body.addView(button("Allow Alarms & reminders"){
            if(Build.VERSION.SDK_INT>=31)a.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+a.packageName)))
            d.dismiss()
        })
        body.addView(button("Alarm sound and vibration settings"){ReminderEngine.channel(a);a.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,a.packageName).putExtra(Settings.EXTRA_CHANNEL_ID,ReminderEngine.CHANNEL))})
        body.addView(button("Hourly feeling check-ins"){HourlyCheckIns.settings(a)})
        body.addView(button("Check in now"){HourlyCheckIns.open(a)})
        body.addView(button("Test alert now"){if(ReminderEngine.allowed(a))ReminderEngine.test(a)else AlertDialog.Builder(a).setMessage("Allow notifications first.").setPositiveButton("OK",null).show()})
        body.addView(button("Test alert in 1 minute"){try{ReminderEngine.testLater(a);Toast.makeText(a,"Test scheduled. Lock the screen to check delivery.",Toast.LENGTH_LONG).show()}catch(ex:Exception){error(ex)}})
        for(p in store.medications())body.addView(button(p.optString("medication_name")+"\nDose alerts: "+(if(p.optBoolean("dose_reminders"))"on"else"off")+" · Meals: "+p.optString("meal_reminders","off")){d.dismiss();medicationReminder(p)})
        if(store.medications().isEmpty())body.addView(text("Set up a medication first, then enable its reminders here."))
        d.show()
    }
    private fun medicationReminder(p:JSONObject){
        var shift=p.optBoolean("shift_late_doses",false);var dose=p.optBoolean("dose_reminders");var meal=p.optString("meal_reminders","off");var before=p.optInt("meal_before_minutes",180);var after=p.optInt("meal_after_minutes",60)
        val b=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(20,12,20,12)}
        val d=AlertDialog.Builder(a).setTitle(p.optString("medication_name")).setView(ScrollView(a).apply{addView(b)}).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create()
        fun render(){b.removeAllViews();b.addView(text("Match food timing to your own medication instructions. Meal reminders are optional and are not a confirmed safe eating window. After-taken reminders need an exact taken date and time."))
            if(p.optString("schedule").isBlank() || !ReminderPlan.daily(p))b.addView(text("Scheduled dose and before-meal alerts need fixed times with a daily frequency. After-taken meal reminders can be used without fixed times."))
            b.addView(button("Dose alerts: "+if(dose)"ON"else"OFF"){dose=!dose;render()})
            b.addView(button("Timing: "+if(shift)"shift later reminders after a late dose"else"fixed clock times"){shift=!shift;render()})
            b.addView(text("Shift mode keeps the gaps between your planned times, moves later reminders when a linked dose is late, and adjusts before-dose meal alerts. It never advances an alert before its original time. Use only for a schedule that permits this timing. Planned slots remain unchanged."))
            val modes=listOf("off" to "Off","before" to "Before scheduled dose","after" to "After recorded taken dose","both" to "Both")
            for((key,title)in modes)b.addView(button((if(meal==key)"✓ "else"")+"Meal reminders: "+title){meal=key;render()})
            b.addView(button("Before scheduled dose: $before minutes"){val options=listOf(30,60,90,120,180,240,300,360);AlertDialog.Builder(a).setTitle("Minutes before scheduled dose").setItems(options.map{"$it minutes"}.toTypedArray()){_,i->before=options[i];render()}.show()})
            b.addView(button("After actual taken time: $after minutes"){val options=listOf(30,60,90,120,180,240,300,360);AlertDialog.Builder(a).setTitle("Minutes after actual taken time").setItems(options.map{"$it minutes"}.toTypedArray()){_,i->after=options[i];render()}.show()})
        };d.setOnShowListener{d.getButton(-1).setOnClickListener{try{require(!(dose||meal in listOf("before","both")) || (ReminderPlan.daily(p)&&p.optString("schedule").isNotBlank())){"Set fixed times with a daily frequency first, or choose only after-taken meal reminders."};store.reminderOptions(p.getString("id"),dose,meal,before,after,shift);d.dismiss();redraw()}catch(ex:Exception){error(ex)}}};render();d.show()
    }
}


