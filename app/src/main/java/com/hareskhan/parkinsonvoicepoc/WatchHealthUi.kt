package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.*
import android.widget.*
import org.json.JSONObject
import java.time.*

class WatchHealthUi(private val a:Activity,private val store:EntryStore){
    private var resultMessage:String?=null
    private fun label(s:String,size:Float=17f)=TextView(a).apply{text=s;textSize=size;setTextColor(Color.rgb(231,236,239));setPadding(8,16,8,16)}
    private fun action(s:String,fn:()->Unit)=Button(a).apply{text=s;isAllCaps=false;minHeight=(56*a.resources.displayMetrics.density).toInt();setOnClickListener{fn()}}
    fun render(body:LinearLayout){
        body.addView(label("Watches & health",25f))
        body.addView(label("Samsung Health and Fitbit can share supported data with Health Connect on this Android phone. Sync your watch in its companion app, then enable that app’s Health Connect sharing."))
        body.addView(label("Apple Watch uses Apple Health on iPhone. Direct Apple Watch import is not available in this Android build."))
        val available=Build.VERSION.SDK_INT>=34
        val granted=permissions.filter{a.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED}
        body.addView(label(if(!available)"This build’s Health Connect reader requires Android 14 or newer."else "Health access: ${granted.size} of ${permissions.size} read permissions allowed"))
        val status=label(resultMessage?:"Tap Import to read the last 7 days. Imported health data stays on this phone.")
        body.addView(action("Allow health data access"){
            if(available)try{a.requestPermissions(permissions,42)}catch(e:Exception){status.text="Could not request access. Open Health Connect settings."}
            else status.text="Android 14 or newer is required for this reader."
        })
        body.addView(action("Open Health Connect settings"){
            if(available)try{a.startActivity(Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS").putExtra(Intent.EXTRA_PACKAGE_NAME,a.packageName))}
            catch(_:Exception){status.text="Health Connect settings are unavailable on this device."}
        })
        val import=action("Import last 7 days"){}
        import.setOnClickListener{
            if(!available){status.text="Android 14 or newer is required.";return@setOnClickListener}
            if(permissions.none{a.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED}){status.text="Allow at least one read permission first.";return@setOnClickListener}
            import.isEnabled=false;status.text="Reading Health Connect…"
            HealthReadEngine(a,store).read{message->if(!a.isDestroyed){resultMessage=message;body.removeAllViews();render(body)}}
        };body.addView(import);body.addView(status)
        body.addView(action("Remove imported health data from this app"){
            AlertDialog.Builder(a).setTitle("Remove imported health data?").setMessage("Manual logs and the original records in Health Connect will remain.")
                .setPositiveButton("Remove"){_,_->try{store.clearHealth();resultMessage="Imported health data removed from this app.";body.removeAllViews();render(body)}catch(_:Exception){status.text="Could not remove imported data. Please retry."}}.setNegativeButton("Keep",null).show()
        })
        body.addView(label("Imported records are shown by source app to avoid adding overlapping step or heart-rate records together. Reimport updates matching source IDs instead of duplicating them.",14f))
        renderImported(body,null)
    }
    fun renderImported(body:LinearLayout,kind:String?){
        val rows=store.healthRecords().filter{kind==null || it.optString("kind")==kind}.sortedByDescending{it.optLong("start_ms")}
        if(rows.isEmpty()){body.addView(label("No imported ${kind?:"health"} records yet.",15f));return}
        body.addView(label("Imported health records",22f))
        for(e in rows.take(100))body.addView(label("${e.optString("label")}\n${DailyLogic.time(e.getLong("start_ms"))}\n${e.optString("summary")}\nSource: ${e.optString("origin")}",15f))
        if(rows.size>100)body.addView(label("Showing the latest 100 of ${rows.size} imported records.",14f))
    }
    companion object{val permissions=arrayOf("android.permission.health.READ_STEPS","android.permission.health.READ_HEART_RATE","android.permission.health.READ_SLEEP","android.permission.health.READ_EXERCISE")}
}

class HealthPrivacyActivity:Activity(){
    override fun onCreate(state:Bundle?){super.onCreate(state)
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,48,32,32)}
        body.addView(TextView(this).apply{textSize=21f;text="Health data privacy"})
        body.addView(TextView(this).apply{textSize=18f;text="With your permission, Parkinson’s Tracker reads steps, heart-rate summaries, exercise and sleep from Health Connect. You choose each permission. Import is manual and foreground-only, limited to the last 7 days. Imported records stay encrypted on this phone and are not included in voice AI requests, uploaded, sold or shared. Source app and record IDs prevent duplicate imports. You can remove imported data in Watches & health and revoke access in Health Connect settings. Revoking access does not delete copies already imported. Manual logs stay separate. Imported health data is not a diagnosis or medication instruction."})
        body.addView(Button(this).apply{text="Done";setOnClickListener{finish()}})
        setContentView(ScrollView(this).apply{addView(body)})
    }
}

@android.annotation.TargetApi(34)
private class HealthReadEngine(private val a:Activity,private val store:EntryStore){
    private val manager=a.getSystemService(android.health.connect.HealthConnectManager::class.java)
    private val end=Instant.now();private val start=end.minus(Duration.ofDays(7))
    private var count=0;private val errors=mutableListOf<String>()
    fun read(done:(String)->Unit){
        readType(android.health.connect.datatypes.StepsRecord::class.java,"steps","android.permission.health.READ_STEPS",{r->
            base(r,"steps",r.startTime,r.endTime).put("label","Steps").put("summary","${r.count} steps in this source interval")
        }){readType(android.health.connect.datatypes.HeartRateRecord::class.java,"heart","android.permission.health.READ_HEART_RATE",{r->
            val values=r.samples.map{it.beatsPerMinute}
            base(r,"heart",r.startTime,r.endTime).put("label","Heart rate").put("summary",if(values.isEmpty())"No samples"else "${values.minOrNull()}–${values.maxOrNull()} bpm · ${values.size} samples")
        }){readType(android.health.connect.datatypes.SleepSessionRecord::class.java,"sleep","android.permission.health.READ_SLEEP",{r->
            base(r,"sleep",r.startTime,r.endTime).put("label",r.title?.toString()?.takeIf{it.isNotBlank()}?:"Sleep session").put("summary","${Duration.between(r.startTime,r.endTime).toMinutes()} min session · not a sleep-stage estimate")
        }){readType(android.health.connect.datatypes.ExerciseSessionRecord::class.java,"exercise","android.permission.health.READ_EXERCISE",{r->
            base(r,"exercise",r.startTime,r.endTime).put("label",r.title?.toString()?.takeIf{it.isNotBlank()}?:"Exercise session").put("summary","${Duration.between(r.startTime,r.endTime).toMinutes()} min")
        }){done("Imported $count source records."+(if(errors.isEmpty())" Updated records are shown below."else " Could not read: ${errors.joinToString()}. Other available records were kept."))}}}}
    }
    private fun base(r:android.health.connect.datatypes.Record,kind:String,start:Instant,end:Instant)=JSONObject()
        .put("id","$kind:${r.metadata.dataOrigin.packageName}:${r.metadata.id}").put("origin",r.metadata.dataOrigin.packageName)
        .put("kind",kind).put("start_ms",start.toEpochMilli()).put("end_ms",end.toEpochMilli())
    private fun <T:android.health.connect.datatypes.Record> readType(type:Class<T>,kind:String,permission:String,convert:(T)->JSONObject,done:()->Unit){
        if(a.checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){done();return}
        val rows=mutableListOf<JSONObject>()
        fun page(token:Long){
            try{
                val request=android.health.connect.ReadRecordsRequestUsingFilters.Builder(type)
                    .setTimeRangeFilter(android.health.connect.TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build())
                    .setPageSize(500).apply{if(token>=0)setPageToken(token)}.build()
                manager.readRecords(request,a.mainExecutor,object:OutcomeReceiver<android.health.connect.ReadRecordsResponse<T>,android.health.connect.HealthConnectException>{
                    override fun onResult(result:android.health.connect.ReadRecordsResponse<T>){
                        try{
                            rows.addAll(result.records.map(convert))
                            if(result.nextPageToken>=0){require(rows.size<=50000){"Import is too large"};page(result.nextPageToken);return}
                            store.replaceHealth(kind,start.toEpochMilli(),end.toEpochMilli(),rows);count+=rows.size
                        }catch(_:Exception){errors.add(kind)}
                        done()
                    }
                    override fun onError(error:android.health.connect.HealthConnectException){errors.add(kind);done()}
                })
            }catch(_:Exception){errors.add(kind);done()}
        };page(-1)
    }
}
