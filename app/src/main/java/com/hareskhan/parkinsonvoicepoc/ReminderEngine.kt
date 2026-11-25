package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import android.media.AudioAttributes
import android.media.RingtoneManager
import java.time.ZonedDateTime

object ReminderEngine {
    const val CHANNEL="dose_alarms_v1"
    const val UNDO_CHANNEL="dose_undo_v1"
    const val UNDO_PREFIX="dose-undo:"
    private fun prefs(c:Context)=c.getSharedPreferences("reminder_delivery",Context.MODE_PRIVATE)
    private fun manager(c:Context)=c.getSystemService(AlarmManager::class.java)
    fun exact(c:Context)=Build.VERSION.SDK_INT<31 || manager(c).canScheduleExactAlarms()
    fun allowed(c:Context):Boolean {val nm=c.getSystemService(NotificationManager::class.java);return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE}
    fun channel(c:Context){
        val ch=NotificationChannel(CHANNEL,"Dose and meal alarms",NotificationManager.IMPORTANCE_HIGH).apply{
            description="Medication and optional meal reminders";enableVibration(true);vibrationPattern=longArrayOf(0,700,300,700,300,1000)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            lockscreenVisibility=Notification.VISIBILITY_PRIVATE
        };c.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(HourlyCheckIns.CHANNEL,"Hourly feeling check-ins",NotificationManager.IMPORTANCE_HIGH).apply{description="A gentle reminder to record how you feel";lockscreenVisibility=Notification.VISIBILITY_PRIVATE})
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(UNDO_CHANNEL,"Recent dose undo",NotificationManager.IMPORTANCE_DEFAULT).apply{description="10-minute undo confirmation after tapping Taken";setSound(null,null);enableVibration(false);lockscreenVisibility=Notification.VISIBILITY_PRIVATE})
    }
    fun launch(c:Context,event:ReminderEvent?=null):Intent=Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("reminder_profile",event?.profileId).putExtra("reminder_scheduled",event?.scheduled).putExtra("reminder_type",event?.type)
    private fun pi(c:Context,key:String,action:String="fire"):PendingIntent=PendingIntent.getBroadcast(c,0,
        Intent(c,ReminderReceiver::class.java).setAction(action).setData(Uri.parse("tracker-reminder://event/"+Uri.encode(key))).putExtra("key",key),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun schedule(c:Context,key:String,at:Long):Boolean {
        val p=pi(c,key)
        // A user-visible alarm-clock alarm wakes through idle; no silent inexact fallback for medication alerts.
        return try{
            if(key=="refresh")manager(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,p)
            else manager(c).setAlarmClock(AlarmManager.AlarmClockInfo(at,PendingIntent.getActivity(c,0,launch(c),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)),p)
            true
        }catch(_:SecurityException){false}
    }
    @Synchronized fun rebuild(c:Context){
        channel(c);val pref=prefs(c);val old=pref.getStringSet("scheduled",emptySet())!!.toSet()
        for(k in old)manager(c).cancel(pi(c,k))
        val scheduled=mutableSetOf<String>()
        if(exact(c)&&allowed(c)){
            val store=try{EntryStore(c)}catch(_:Exception){return}
            val now=ZonedDateTime.now();val ms=System.currentTimeMillis()
            val events=ReminderPlan.events(store.medications(),store.entries(),now,store.motorCheckIns())
            val valid=events.map{it.key}.toSet()
            val edit=pref.edit()
            for((k,_)in pref.all)if(k.startsWith("snooze:")){
                val eventKey=k.removePrefix("snooze:");val event=events.find{it.key==eventKey}
                if(event==null || pref.getLong("snooze_base:"+eventKey,Long.MIN_VALUE)!=event.at){edit.remove(k).remove("snooze_base:"+eventKey);c.getSystemService(NotificationManager::class.java).cancel(eventKey,1)}
            }
            edit.apply()
            // Cancel displayed alarms which no longer correspond to an unconfirmed event.
            val nm=c.getSystemService(NotificationManager::class.java)
            for(n in nm.activeNotifications)if(n.tag!=null && n.tag!="test" && !n.tag.startsWith(UNDO_PREFIX)){
                val event=events.find{it.key==n.tag}
                if(event==null || event.at!=n.notification.`when`)nm.cancel(n.tag,n.id)
            }
            val future=events.map{e->e to ReminderPlan.deliveryTime(e.at,pref.getLong("snooze:"+e.key,0),pref.getLong("snooze_base:"+e.key,Long.MIN_VALUE))}.filter{it.second>ms}.sortedBy{it.second}.take(100)
            for((e,at) in future)if(schedule(c,e.key,at))scheduled.add(e.key)
            if(events.any{it.type=="dose"||it.key.startsWith("before:")}){
                val refresh=now.toLocalDate().plusDays(1).atStartOfDay(now.zone).plusMinutes(1).toInstant().toEpochMilli()
                if(schedule(c,"refresh",refresh))scheduled.add("refresh")
            }
        }else {val nm=c.getSystemService(NotificationManager::class.java);for(n in nm.activeNotifications)if(n.tag!=null)nm.cancel(n.tag,n.id)}
        pref.edit().putStringSet("scheduled",scheduled).apply()
    }
    fun testLater(c:Context){check(exact(c)&&allowed(c)){"Allow notifications and Alarms & reminders first."};check(schedule(c,"test",System.currentTimeMillis()+60000)){"Alarm permission changed. Open Reminders to review access."}}
    fun test(c:Context){channel(c);notify(c,ReminderEvent("test",System.currentTimeMillis(),"test","","","Test reminder","This is a test. No medication has been recorded. Alarm volume and phone notification settings control sound."))}
    fun notify(c:Context,e:ReminderEvent){
        if(!allowed(c))return
        val content=PendingIntent.getActivity(c,e.key.hashCode(),launch(c,e).setData(Uri.parse("tracker-reminder://open/"+Uri.encode(e.key))),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val snooze=PendingIntent.getActivity(c,e.key.hashCode(),Intent(c,SnoozeActivity::class.java).setData(Uri.parse("tracker-reminder://snooze/"+Uri.encode(e.key))).putExtra("key",e.key).putExtra("base",e.at),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b=Notification.Builder(c,if(e.type=="motor")HourlyCheckIns.CHANNEL else CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(e.title).setContentText(e.text)
            .setStyle(Notification.BigTextStyle().bigText(e.text)).setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setWhen(e.at).setContentIntent(content).setAutoCancel(true).setTimeoutAfter(30*60000L)
            .apply{
                if(e.type=="dose"){
                    val takenPi=PendingIntent.getBroadcast(c,("taken:"+e.key).hashCode(),
                        Intent(c,ReminderReceiver::class.java).setAction("taken").setData(Uri.parse("tracker-reminder://taken/"+Uri.encode(e.key)))
                            .putExtra("key",e.key).putExtra("profile",e.profileId).putExtra("scheduled",e.scheduled),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    addAction(Notification.Action.Builder(null,"Taken",takenPi).build())
                }else{
                    addAction(Notification.Action.Builder(null,if(e.type=="motor")"Check in"else"Open tracker",content).build())
                }
            }
            .addAction(Notification.Action.Builder(null,"Snooze…",snooze).build())
            .addAction(Notification.Action.Builder(null,"Dismiss",pi(c,e.key,"dismiss")).build())
        if(e.type=="dose"){
            val alert=DoseAlertActivity.intent(c,e)
            b.setFullScreenIntent(PendingIntent.getActivity(c,("full"+e.key).hashCode(),alert,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),true)
        }
        val n=b.build();if(e.type!="motor")n.flags=n.flags or Notification.FLAG_INSISTENT
        // Insistent alarm sound stops when the notification is opened, dismissed or snoozed.
        c.getSystemService(NotificationManager::class.java).notify(e.key,1,n)
    }
    @Synchronized fun snoozeUntil(c:Context,key:String,base:Long,at:Long){
        check(at>System.currentTimeMillis()){ "Choose a future snooze time." }
        check(exact(c)&&allowed(c)){ "Allow notifications and Alarms & reminders first." }
        if(key=="test"){
            check(schedule(c,key,at)){ "Could not schedule the test reminder." }
        }else{
            val store=EntryStore(c)
            val e=ReminderPlan.events(store.medications(),store.entries(),ZonedDateTime.now(),store.motorCheckIns()).find{it.key==key}
            check(e!=null && e.at==base){ "This reminder changed or was completed. Open the tracker to review it." }
            check(schedule(c,key,at)){ "Could not schedule the reminder." }
            prefs(c).edit().putLong("snooze:$key",at).putLong("snooze_base:$key",base).apply()
            val keys=prefs(c).getStringSet("scheduled",emptySet())!!.toMutableSet();keys.add(key)
            prefs(c).edit().putStringSet("scheduled",keys).apply()
        }
        c.getSystemService(NotificationManager::class.java).cancel(key,1)
    }
    fun receive(c:Context,i:Intent){
        if(i.action in listOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_MY_PACKAGE_REPLACED,AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)){rebuild(c);HourlyCheckIns.rebuild(c,true);return}
        val key=i.getStringExtra("key")?:return
        val nm=c.getSystemService(NotificationManager::class.java)
        if(i.action=="dismiss"){nm.cancel(key,1);return}
        if(i.action=="undo_taken"){
            val id=i.getStringExtra("entry_id")?:return
            cancelUndoNotification(c,id)
            EntryStore.shared(c).removeEntry(id)
            return
        }
        if(i.action=="taken"){
            nm.cancel(key,1)
            val profile=i.getStringExtra("profile").orEmpty()
            val scheduled=i.getStringExtra("scheduled").orEmpty()
            if(profile.isNotBlank()){
                val saved=EntryStore.shared(c).recordTaken(profile,scheduled)
                notifyTakenUndo(c,saved)
            }
            return
        }
        if(key=="refresh"){rebuild(c);HourlyCheckIns.rebuild(c,true);return}
        if(key=="test"){
            if(i.action=="snooze"){nm.cancel(key,1);if(exact(c))schedule(c,key,System.currentTimeMillis()+600000)}else test(c)
            return
        }
        val store=EntryStore(c);val e=ReminderPlan.events(store.medications(),store.entries(),ZonedDateTime.now(),store.motorCheckIns()).find{it.key==key}
        if(i.action=="snooze"){
            nm.cancel(key,1)
            if(e!=null&&exact(c)){val at=System.currentTimeMillis()+600000; prefs(c).edit().putLong("snooze:$key",at).putLong("snooze_base:$key",e.at).apply();rebuild(c)}
            return
        }
        if(e!=null && ReminderPlan.deliveryTime(e.at,prefs(c).getLong("snooze:$key",0),prefs(c).getLong("snooze_base:$key",Long.MIN_VALUE))<=System.currentTimeMillis()+1000){prefs(c).edit().remove("snooze:$key").remove("snooze_base:$key").apply();notify(c,e)}
        rebuild(c)
    }
    fun notifyTakenUndo(c:Context,entry:org.json.JSONObject){
        if(!allowed(c))return
        channel(c)
        val id=entry.optString("id");if(id.isBlank())return
        val name=entry.optString("medication_name").ifBlank{"Medication"}
        val at=DailyLogic.actualTime(entry)?:System.currentTimeMillis()
        val time=DailyLogic.time(at).substringAfter(", ")
        val open=PendingIntent.getActivity(c,("open-undo:"+id).hashCode(),launch(c).putExtra("dose_saved_id",id),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val undo=PendingIntent.getBroadcast(c,("undo:"+id).hashCode(),
            Intent(c,ReminderReceiver::class.java).setAction("undo_taken").setData(Uri.parse("tracker-reminder://undo/"+Uri.encode(id)))
                .putExtra("key",UNDO_PREFIX+id).putExtra("entry_id",id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n=Notification.Builder(c,UNDO_CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Logged $name · $time")
            .setContentText("Tap Undo if tapped by mistake (available 10 min).")
            .setWhen(at).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
            .setTimeoutAfter(MotorLogic.DOSE_UNDO_WINDOW_MS)
            .addAction(Notification.Action.Builder(null,"Undo",undo).build())
            .build()
        c.getSystemService(NotificationManager::class.java).notify(UNDO_PREFIX+id,1,n)
    }
    fun cancelUndoNotification(c:Context,entryId:String){
        if(entryId.isNotBlank())c.getSystemService(NotificationManager::class.java).cancel(UNDO_PREFIX+entryId,1)
    }
}
class ReminderReceiver:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){try{ReminderEngine.receive(c,i)}catch(_:Exception){android.util.Log.e("TrackerReminders","Could not rebuild reminders; open tracker to review permissions.")}}}


