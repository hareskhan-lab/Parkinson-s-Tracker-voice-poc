package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class TrackerUi(private val a: Activity, private val store: EntryStore,
    private val talk: (String)->Unit, private val stop: ()->Unit, private val active: ()->Boolean,
    private val settings: ()->Unit, private val save: (JSONObject)->Unit,
    private val homeTalk: ()->Unit = { talk("") }) {
    var screen="Home"
    private val bg=Color.rgb(21,23,25)
    private val panel=Color.rgb(34,37,41)
    private val white=Color.rgb(245,246,247)
    private val muted=Color.rgb(157,163,170)
    private val blue=Color.rgb(67,129,242)
    val status=label("Ready when you are",14f,muted)
    private lateinit var body:LinearLayout
    private val rhythm=RhythmUi(a,store)
    val motor=MotorHome(a,store,{render()},{if(active())stop()else homeTalk()},{active()})
    private var setupWizard:MedicationSetupWizard?=null
    private var startAssistant:Button?=null
    private var stopAssistant:Button?=null
    private var transcript:TextView?=null
    private var transcriptScroll:ScrollView?=null
    private var announcedProposal:String?=null
    init {
        a.window.statusBarColor=bg; a.window.navigationBarColor=bg; a.window.decorView.systemUiVisibility=0
        status.accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
        render()
    }
    private fun dp(n:Int)=(n*a.resources.displayMetrics.density).toInt()
    private fun pad()=Look.pagePad(a)
    private fun shape(color:Int)=Look.pressable(a,color,12)
    private fun haptic(v:View){Look.haptic(v)}
    private fun label(value:String,size:Float=16f,color:Int=white,bold:Boolean=false)=TextView(a).apply {
        text=value;textSize=size;setTextColor(color);typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL);setLineSpacing(dp(3).toFloat(),1f)
    }
    private fun gap(n:Int=16){body.addView(Space(a),LinearLayout.LayoutParams(1,dp(n)))}
    private fun rule(parent:LinearLayout=body){parent.addView(View(a).apply {setBackgroundColor(Color.rgb(48,51,55)); importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO},LinearLayout.LayoutParams(-1,dp(1)))}
    private fun action(title:String,primary:Boolean=false,fn:()->Unit)=Button(a).apply {
        text=title;isAllCaps=false;textSize=18f;setTextColor(if(primary)Look.ink(blue) else white);minimumHeight=dp(64);minHeight=dp(64);background=shape(if(primary)blue else panel)
        setPadding(dp(14),dp(12),dp(14),dp(12));contentDescription=title;maxLines=4
        var lastTap=0L
        setOnClickListener{v->
            val now=System.currentTimeMillis(); if(!TremorGuard.accept(lastTap,now)) return@setOnClickListener; lastTap=now
            haptic(v); fn()
        }
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)}
    }
    private fun section(title:String){gap(26);body.addView(label(title.uppercase(),12f,muted,true).apply{letterSpacing=.14f});gap(8)}
    private fun row(title:String,subtitle:String,fn:()->Unit){
        val row=LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(0,dp(18),0,dp(18));minimumHeight=dp(80);background=Look.pressable(a,bg,12)}
        val lines=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
        lines.addView(label(title,20f,bold=true));if(subtitle.isNotBlank())lines.addView(label(subtitle,15f,muted))
        row.addView(MenuIcon(a,title),LinearLayout.LayoutParams(dp(27),dp(27)).apply{marginEnd=dp(20)})
        row.addView(lines,LinearLayout.LayoutParams(0,-2,1f));row.addView(label("›",30f,muted).apply{setPadding(dp(16),0,dp(4),0); importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO})
        row.isFocusable=true;row.isClickable=true;row.contentDescription="$title. $subtitle"
        var lastTap=0L
        row.setOnClickListener{v->
            val now=System.currentTimeMillis(); if(!TremorGuard.accept(lastTap,now)) return@setOnClickListener; lastTap=now
            haptic(v); fn()
        }
        body.addView(row);rule()
    }
    fun render(){
        transcript=null;transcriptScroll=null;startAssistant=null;stopAssistant=null
        val root=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(bg)}
        root.setOnApplyWindowInsetsListener{v,i->v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom);i}
        val side=pad()
        val largeType=a.resources.configuration.fontScale>=1.3f
        val header=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(side,dp(16),side,dp(12))}
        val top=LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        if(screen!="Home")top.addView(action("‹"){goHome()}.apply{contentDescription="Back to Home";textSize=30f;layoutParams=LinearLayout.LayoutParams(dp(64),-2).apply{marginEnd=dp(10); topMargin=0}})
        val titles=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL}
        titles.addView(label(if(screen=="Home")"Parkinson’s"else screen,if(largeType)22f else 25f,bold=true).apply{maxLines=2})
        titles.addView(label(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMMM d")),14f,muted).apply{maxLines=2})
        if(largeType){
            top.addView(Space(a),LinearLayout.LayoutParams(0,1,1f))
            top.addView(action("Settings"){settings()}.apply{textSize=16f;contentDescription="Settings";layoutParams=LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(8); topMargin=0}; minWidth=dp(96); minimumWidth=dp(96)})
            header.addView(top,LinearLayout.LayoutParams(-1,-2))
            header.addView(titles,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
        }else{
            top.addView(titles,LinearLayout.LayoutParams(0,-2,1f))
            top.addView(action("Settings"){settings()}.apply{textSize=16f;contentDescription="Settings";layoutParams=LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(8); topMargin=0}; minWidth=dp(96); minimumWidth=dp(96)})
            header.addView(top,LinearLayout.LayoutParams(-1,-2))
        }
        root.addView(header)
        (status.parent as? ViewGroup)?.removeView(status);status.setPadding(side,0,side,dp(10));root.addView(status)
        body=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(side,dp(8),side,dp(28))}
        root.addView(ScrollView(a).apply{isFillViewport=true;addView(body)},LinearLayout.LayoutParams(-1,0,1f))
        when(screen){
            "Home"->home()
            "My daily rhythm"->rhythm.render(body)
            "Medications"->medications()
            "History"->history()
            "Activity"->{DailyUi(a,store,{render()}).render(body,"activity");WatchHealthUi(a,store).renderImported(body,"exercise")}
            "Meals"->DailyUi(a,store,{render()}).render(body,"meal")
            "Sleep"->{DailyUi(a,store,{render()}).render(body,"sleep");WatchHealthUi(a,store).renderImported(body,"sleep")}
            "Watches & health"->WatchHealthUi(a,store).render(body)
            "MyChart medications"->MedicalImportUi(a,store,{render()}).render(body)
            "Daily log"->DailyUi(a,store,{render()}).render(body)
            "Trends"->TrendsUi(a,store,{render()},{open("Doctor report")}).render(body)
            "Doctor report"->DoctorReportUi(a,store,{render()}).render(body)
            "Medication setup"->{if(setupWizard==null)startSetup(false)else setupWizard!!.render(body)}
            else->voice()
        }
        a.setContentView(root)
    }
    fun saveState(state:android.os.Bundle){state.putString("tracker_screen",screen);rhythm.saveState(state)}
    fun restoreState(state:android.os.Bundle){
        val saved=state.getString("tracker_screen","Home")
        screen=if(saved in listOf("Home","My daily rhythm","Medications","History","Activity","Meals","Sleep","Watches & health","MyChart medications","Assistant","Medication setup","Trends","Doctor report"))saved else "Home"
        rhythm.restoreState(state);render()
    }
    fun goHome(){screen="Home";render()}
    private fun open(target:String){screen=target;render()}
    fun updateAssistantControls(){
        val running=active()
        startAssistant?.apply{
            isEnabled=!running;alpha=if(running).35f else 1f
            contentDescription=if(running)"Start assistant, unavailable while listening" else "Start assistant"
        }
        stopAssistant?.apply{
            isEnabled=running;alpha=if(running)1f else .35f
            contentDescription=if(running)"Stop assistant" else "Stop assistant, unavailable"
        }
    }
    private fun assistantControls(){
        val stacked=a.resources.configuration.fontScale>=1.3f
        val controls=LinearLayout(a).apply{orientation=if(stacked)LinearLayout.VERTICAL else LinearLayout.HORIZONTAL;setPadding(0,0,0,dp(12))}
        fun button(start:Boolean)=Button(a).apply{
            text=if(start)"Start assistant"else"Stop assistant";isAllCaps=false;textSize=16f;setTextColor(white)
            contentDescription=text;minimumHeight=dp(88);minHeight=dp(88);background=shape(panel);gravity=Gravity.CENTER
            setPadding(dp(8),dp(12),dp(8),dp(12));compoundDrawablePadding=dp(6);maxLines=3
            setCompoundDrawablesWithIntrinsicBounds(null,AssistantControlIcon(start,dp(32)),null,null)
            var lastTap=0L
            setOnClickListener{v->
                val now=System.currentTimeMillis(); if(!TremorGuard.accept(lastTap,now)) return@setOnClickListener; lastTap=now
                haptic(v)
                if(start){if(!active())homeTalk()}else if(active())stop();updateAssistantControls()
            }
        }
        startAssistant=button(true);stopAssistant=button(false)
        if(stacked){
            controls.addView(startAssistant,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
            controls.addView(stopAssistant,LinearLayout.LayoutParams(-1,-2))
        }else{
            controls.addView(startAssistant,LinearLayout.LayoutParams(0,-2,1f).apply{marginEnd=dp(6)})
            controls.addView(stopAssistant,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(6)})
        }
        body.addView(controls);updateAssistantControls()
    }
    /** One tap: builds the 7-day doctor report on this phone and opens the share sheet. Large targets for tremor. */
    private fun weeklySummary(){
        val line=LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL}
        val (from,to)=ReportLogic.rangeFor(7)
        val stacked=a.resources.configuration.fontScale>=1.3f
        if(stacked){
            body.addView(Look.button(a,"Weekly summary (7 days)\nShare PDF with your doctor",Look.accent,88,19f){shareReport(a,store,from,to,pdf=true,csv=false)}
                .apply{contentDescription="Weekly summary, last 7 days. Makes the doctor report PDF and opens share."})
            body.addView(Look.button(a,"Weekly CSV",Look.panel,72,19f){shareReport(a,store,from,to,pdf=false,csv=true)}
                .apply{contentDescription="Weekly CSV of all logs, last 7 days."})
        }else{
            line.addView(Look.button(a,"Weekly summary (7 days)\nShare PDF with your doctor",Look.accent,88,19f){shareReport(a,store,from,to,pdf=true,csv=false)}
                .apply{contentDescription="Weekly summary, last 7 days. Makes the doctor report PDF and opens share.";layoutParams=LinearLayout.LayoutParams(0,-2,2f).apply{marginEnd=dp(10); topMargin=dp(12)}})
            line.addView(Look.button(a,"CSV",Look.panel,88,19f){shareReport(a,store,from,to,pdf=false,csv=true)}
                .apply{contentDescription="Weekly CSV of all logs, last 7 days.";layoutParams=LinearLayout.LayoutParams(0,-2,1f).apply{topMargin=dp(12)}})
            body.addView(line)
        }
    }
    private fun home(){
        assistantControls()
        val profiles=store.medications();val entries=store.entries();val feelings=store.rhythmEntries()
        val day=LocalDate.now();val plans=MedicationLogic.occurrences(profiles,entries,day)
        val next=plans.firstOrNull{it.optString("status")!="taken"}
        if(a.packageName.endsWith(".preview"))body.addView(label("Design preview · separate test records",15f,Color.rgb(232,190,103)))
        body.addView(label("YOUR DAILY RHYTHM",12f,muted,true).apply{letterSpacing=.14f})
        val doses=entries.filter{it.optString("kind")=="medication"}.mapNotNull{e->DailyLogic.actualTime(e)?.takeIf{it<=System.currentTimeMillis() && RhythmLogic.onDay(it,day)}?.let{it to e}}
        val today=feelings.filter{RhythmLogic.onDay(it.getLong("at_ms"),day)}
        body.addView(RhythmGraph(a,day,today,doses,recording=false).apply{minimumHeight=dp(220)},LinearLayout.LayoutParams(-1,dp(if(a.resources.configuration.screenWidthDp>=600) 260 else 220)))
        gap(12);motor.render(body);gap(12)
        VoiceProposals.pending?.let{proposalCard(it)}
        val latest=today.lastOrNull()
        body.addView(label(if(latest==null)"Your next check-in starts here"else "Last feeling ${RhythmLogic.displayScore(latest.getInt("score"))} · ${DailyLogic.time(latest.getLong("at_ms"))}",16f,muted))
        body.addView(action(if(profiles.isEmpty())"Set up medication"else"Log a dose",true){if(profiles.isEmpty()){screen="Medications";render();catalog()}else chooseDose()})
        gap(16)
        weeklySummary()
        gap(8)
        row("Check in now","One tap to record how you feel"){HourlyCheckIns.open(a)}
        row("My daily rhythm","Rotate, zoom and explore dose intervals"){open("My daily rhythm")}
        row("Trends","Your week: symptoms, OFF times and doses"){open("Trends")}
        row("Doctor visit report","Share a PDF summary and CSV of your logs"){open("Doctor report")}
        row("Medications",if(next==null)"${profiles.size} saved medications"else "Next unconfirmed · ${next.optString("planned_time")} · ${next.optString("medication_name")}"){open("Medications")}
        row("Activity","Walking, exercise and physical therapy"){open("Activity")}
        row("Meals","Food, protein and meal times"){open("Meals")}
        row("Sleep","Night sleep and naps"){open("Sleep")}
        row("History","Doses, symptoms and daily records"){open("History")}
        row("Assistant","Talk or log symptoms by voice"){talk("")}
        row("Reminders","Medication and meal alerts"){DailyUi(a,store,{render()}).reminders()}
        row("Dose timing","Crexont every ~5 h from your actual dose"){motor.timingSettings()}
        row("Watches & health","Samsung Health, Fitbit and Apple Watch options"){open("Watches & health")}
        row("MyChart medications","Import and review your medication list"){open("MyChart medications")}
        if(store.draft()!=null)row("Continue your draft","Your unfinished entry is kept"){open("Assistant")}
        if(plans.isNotEmpty()){
            section("Today’s plan")
            for(p in plans)row(p.getString("planned_time")+"   "+p.getString("medication_name"),if(p.getString("status")=="taken")"Taken · "+p.optString("actual_time")else"Unconfirmed · tap to log actual time"){
                if(p.getString("status")=="taken")open("History")else quickDose(profiles.first{it.getString("id")==p.getString("profile_id")},p.getString("scheduled_for"))
            }
        }
    }
    private fun medications(){
        body.addView(label("Set up once. Log with a word.",23f,bold=true));gap(8)
        body.addView(label("Your confirmed strength, amount and schedule are remembered for future doses.",16f,muted))
        for(p in store.medications())row(p.optString("medication_name")+" · "+p.optString("schedule").ifBlank{"No planned times"},p.optString("strength")+" · "+p.optString("dose_amount")+"\n"+p.optString("frequency")){
            AlertDialog.Builder(a).setTitle(p.optString("medication_name")).setItems(arrayOf("Log a dose","Review or change setup")){_,i->if(i==0)quickDose(p)else openProfile(JSONObject().put("profile_id",p.getString("id")))}.show()
        }
        body.addView(action("Add medication",true){catalog()});body.addView(action("Set up by voice"){talk("set up a medication profile once, including strength, amount taken and frequency")})
        if(store.draft()?.optString("kind")=="medication_setup")draft()
        section("Medication reference")
        body.addView(label("US reference names from APDA; product label strengths from FDA / DailyMed. Reviewed October 23, 2026. Assisted entry is available for other labels.",13f,muted))
    }
    private fun input(hint:String,value:String)=EditText(a).apply{textSize=19f;setTextColor(white);setHintTextColor(muted);setText(value);this.hint=hint;minHeight=dp(56);setPadding(dp(4),dp(10),dp(4),dp(12));backgroundTintList=ColorStateList.valueOf(muted)}
    private fun watch(fn:()->Unit)=object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){};override fun afterTextChanged(s:Editable?){fn()}}
    private fun startSetup(renderNow:Boolean=true){
        screen="Medication setup"
        setupWizard=MedicationSetupWizard(a,store,{render()},{screen="Medications";render()},
            {entry->screen="Medications";setupWizard=null;save(entry)},
            {screen="Assistant";setupWizard=null;talk("set up the medication not found in the catalog without keyboard entry")})
        if(renderNow)render()else setupWizard!!.render(body)
    }
    private fun catalog(){
        try{if(active())stop();store.switchDraft("medication_setup");startSetup()}catch(e:Exception){error(e.message)}
    }
    private fun openProfile(args:JSONObject){try{if(active())stop();store.prepareMedication(args);startSetup()}catch(e:Exception){error(e.message)}}
    private fun chooseDose(){val p=store.medications();if(p.isEmpty()){screen="Medications";render();catalog()}else if(p.size==1)quickDose(p[0])else AlertDialog.Builder(a).setTitle("Which medication?").setItems(p.map{it.optString("medication_name")+" · "+it.optString("strength")}.toTypedArray()){_,i->quickDose(p[i])}.show()}
    private fun quickDose(p:JSONObject,scheduled:String=""){try{
        if(store.draft()?.optString("kind")=="medication"){screen="Assistant";render();error("Review and save your unfinished dose, or discard it before logging another dose.");return}
        if(scheduled.isBlank()){
            val plans=MedicationLogic.occurrences(listOf(p),store.entries(),LocalDate.now()).filter{it.getString("status")!="taken"}
            if(plans.isNotEmpty()){
                AlertDialog.Builder(a).setTitle("Which planned dose?").setItems((plans.map{it.getString("planned_time")}+"Unscheduled dose").toTypedArray()){_,i->quickDose(p,if(i<plans.size)plans[i].getString("scheduled_for")else"unscheduled")}.setNegativeButton("Cancel",null).show();return
            }
        }
        store.prepare(JSONObject().put("kind","medication").put("profile_id",p.getString("id")).apply{if(scheduled.isNotBlank()&&scheduled!="unscheduled")put("scheduled_for",scheduled)});screen="Assistant";render()
    }catch(e:Exception){error(e.message)}}
    fun openReminder(profile:String,scheduled:String,type:String){
        if(type=="dose"){
            val p=store.medications().find{it.optString("id")==profile}
            val done=scheduled.isNotBlank()&&store.entries().any{it.optString("profile_id")==profile&&it.optString("scheduled_for")==scheduled}
            if(p!=null&&!done)quickDose(p,scheduled)else{screen="History";render()}
        }else if(type=="motor")MotorCheckInActivity.open(a)
        else{screen="Daily log";render()}
    }
    private fun history(){body.addView(label("Your saved record",24f,bold=true));gap(8);body.addView(label("Planned and actual times stay separate. A dose stays unconfirmed until you save it.",16f,muted))
        if(store.entries().isEmpty()&&store.dailyLogs().isEmpty()){gap(40);body.addView(label("No entries yet",25f,bold=true));body.addView(label("Your saved doses, symptoms and daily logs will appear here.",16f,muted))}
        for(e in store.dailyLogs())row(e.getString("label"),DailyLogic.summary(e)){DailyUi(a,store,{render()}).review(e)}
        for(e in store.entries())row(if(e.optString("kind")=="medication")e.optString("medication_name")else"Symptoms",EntryDraft.summary(e)+(if(e.optString("scheduled_for").isBlank())""else"\nPlanned: "+e.optString("scheduled_for"))){editHistory(e)}
    }
    private fun editHistory(e:JSONObject){val form=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),dp(16))}
        if(e.optString("kind")=="medication")DateTimeControls.add(a,form,"Dose",DailyLogic.actualTime(e)?:System.currentTimeMillis()){ms->e.put("taken_at_ms",ms).put("time",java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")))}
        for(k in if(e.optString("kind")=="medication")listOf("medication_name","dose","notes")else listOf("symptoms","severity","time","notes")){form.addView(label(EntryStore.fields[k].orEmpty(),13f,muted));val f=input("",e.optString(k));f.addTextChangedListener(watch{e.put(k,f.text.toString());if(k=="time")e.remove("taken_at_ms")});form.addView(f)}
        val d=AlertDialog.Builder(a).setTitle("Review saved entry").setView(ScrollView(a).apply{addView(form)}).setPositiveButton("Save changes",null).setNegativeButton("Cancel",null).create()
        d.setOnShowListener{d.getButton(-1).setOnClickListener{try{store.save(e);d.dismiss();render()}catch(ex:Exception){error(ex.message)}}};d.show()
    }
    private fun voice(){body.addView(label("Ready to listen.",28f,bold=true));gap(8);body.addView(label("Tell me when you took it, or how you feel.",16f,muted))
        VoiceProposals.pending?.let{proposalCard(it)}
        body.addView(action(if(active())"Stop conversation"else"Start conversation",true){if(active())stop()else talk("")})
        section("Conversation");transcript=label(store.conversation().joinToString("\n\n").ifBlank{"Your conversation will appear here."},17f).apply{setTextIsSelectable(true)}
        transcriptScroll=ScrollView(a).apply{addView(transcript)};body.addView(transcriptScroll,LinearLayout.LayoutParams(-1,dp(210)));draft()
        body.addView(action("Log a dose without voice"){chooseDose()});body.addView(action("Write a symptom entry"){store.prepare(JSONObject().put("kind","symptom"));render()})
        section("Continue unfinished work")
        for((name,kind)in listOf("Medication dose" to "medication","Symptoms" to "symptom","Medication setup" to "medication_setup"))body.addView(action(name){store.switchDraft(kind);render()})
    }
    fun updateConversation(){transcript?.text=store.conversation().joinToString("\n\n");transcriptScroll?.post{transcriptScroll?.fullScroll(View.FOCUS_DOWN)}}
    private fun fieldName(k:String)=MedicationLogic.profileFields[k]?:EntryStore.fields[k]?:k
    private fun missing(d:JSONObject)=if(d.optString("kind")=="medication_setup")MedicationLogic.missing(d)else EntryDraft.missingFields(d)
    private fun draft(){val d=store.draft()?:return;val setup=d.optString("kind")=="medication_setup";section(if(setup)"Review medication setup"else"Review your entry")
        if(setup){
            body.addView(label(d.optString("medication_name").ifBlank{"Choose your medication"},24f,bold=true))
            for(key in listOf("strength","dose_amount","frequency"))body.addView(label(d.optString(key).ifBlank{"Not selected"},16f,muted))
            body.addView(action("Continue guided setup",true){startSetup()})
            return
        }
        val info=label("",15f,Color.rgb(128,207,188));body.addView(info);val saveButton=action(if(setup)"Save medication"else"Save entry",true){save(d)}
        fun ready(){val m=missing(d);info.text=if(m.isEmpty())"Ready for your review"else"Still needed: "+m.joinToString(", "){fieldName(it)};saveButton.isEnabled=m.isEmpty();saveButton.alpha=if(saveButton.isEnabled)1f else .4f};ready()
        val linked=d.optString("profile_id").isNotBlank()
        if(!setup&&d.optString("kind")=="medication"&&linked){gap(14);body.addView(label(d.optString("medication_name"),24f,bold=true));body.addView(label(d.optString("strength"),16f,muted))}
        if(!setup)body.addView(action("Use current time"){d.put("time",ZonedDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z"))).put("taken_at_ms",System.currentTimeMillis());store.updateDraft(d);render()})
        if(d.optString("kind")=="medication"){
            if(DailyLogic.actualTime(d)==null)body.addView(label("Taken time: "+d.optString("time").ifBlank{"Choose a time or use current time"},15f,muted))
            DateTimeControls.add(a,body,"Dose",DailyLogic.actualTime(d)?:System.currentTimeMillis()){ms->
                d.put("taken_at_ms",ms).put("time",java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")));store.updateDraft(d);render()
            }
        }
        val keys=if(setup)MedicationLogic.profileFields.keys.toList()else if(d.optString("kind")=="symptom")listOf("symptoms","time","severity","notes")else if(linked)listOf("dose_amount","time","notes")else listOf("medication_name","dose","time","notes")
        for(k in keys.filterNot{it=="time" && d.optString("kind")=="medication"}){gap(12);body.addView(label(fieldName(k),13f,muted));val f=input(if(k=="schedule")"08:00, 14:00, 20:00 (optional)"else"Not provided",d.optString(k)).apply{contentDescription=fieldName(k)}
            f.addTextChangedListener(watch{d.put(k,f.text.toString().take(2000));if(k=="time")d.remove("taken_at_ms");if(k=="dose_amount")d.put("dose",d.optString("dose_amount")+" • "+d.optString("strength"));try{store.updateDraft(d)}catch(_:Exception){status.text="Draft changes could not be kept"};ready()});body.addView(f)}
        if(setup){gap(12);body.addView(label("Strength is the amount in one capsule/tablet. Amount each time is how many you take. Planned times are optional; reminder notifications are not enabled.",13f,muted))}
        body.addView(saveButton);body.addView(action("Discard this draft"){AlertDialog.Builder(a).setTitle("Discard this draft?").setMessage("Saved history and other unfinished drafts will be kept.").setPositiveButton("Discard"){_,_->store.discardDraft();render()}.setNegativeButton("Keep",null).show()})
    }
    /** Voice-proposed check-in: never saved until the user taps Save (or says yes). Unsure → tap choices. */
    private fun proposalCard(p:JSONObject){
        val card=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;background=Look.shape(a,Look.panel,22);setPadding(dp(22),dp(18),dp(22),dp(18))}
        card.addView(Look.label(a,"CONFIRM WHAT I HEARD",12f,Look.accent,true).apply{letterSpacing=.14f})
        val sure=p.optString("state") in MotorLogic.states && p.optString("confidence","high")!="low"
        if(sure){
            val summary=MotorLogic.summary(p)
            card.addView(Look.label(a,summary,24f,bold=true).apply{contentDescription="Heard: $summary"})
            if(p.optString("note").isNotBlank())card.addView(Look.label(a,"“"+p.optString("note")+"”",16f,muted).apply{contentDescription="Note: "+p.optString("note")})
            card.addView(Look.button(a,"Save this check-in",Look.on,80,22f){VoiceProposals.confirm(a){render()}}
                .apply{contentDescription="Save this check-in. $summary"})
            card.addView(Look.button(a,"Change details"){VoiceProposals.pending=null;MotorCheckInActivity.open(a,p);render()}
                .apply{contentDescription="Change details before saving"})
        }else{
            card.addView(Look.label(a,"I wasn’t sure. Tap how you are moving:",19f).apply{contentDescription="I wasn’t sure. Tap how you are moving."})
            for((k,l) in MotorLogic.states)card.addView(Look.button(a,l,Look.stateColor(k),72,21f){p.put("state",k).put("confidence","high");VoiceProposals.pending=p;render()}
                .apply{contentDescription="$l. Use this as how you are moving."})
        }
        card.addView(Look.button(a,"Not now"){VoiceProposals.pending=null;render()}.apply{contentDescription="Not now. Discard what I heard."})
        card.contentDescription=if(sure)"Confirm what I heard. "+MotorLogic.summary(p) else "Confirm what I heard. I wasn’t sure. Tap a choice."
        card.importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
        body.addView(card,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12)})
        val stamp=p.toString()
        if(announcedProposal!=stamp){announcedProposal=stamp;card.announceForAccessibility(card.contentDescription)}
    }
    fun error(message:String?){AlertDialog.Builder(a).setTitle("Please review").setMessage(message?:"The action could not be completed. Your records are kept.").setPositiveButton("OK",null).show()}
}


