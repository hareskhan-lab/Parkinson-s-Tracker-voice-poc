package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** One question per screen. Choices, wheel selectors and clock selectors never summon the keyboard. */
class MedicationSetupWizard(private val a: Activity, private val store: EntryStore,
    private val repaint: () -> Unit, private val exit: () -> Unit,
    private val save: (JSONObject) -> Unit, private val voice: () -> Unit) {
    private var data = store.draft()?.takeIf { it.optString("kind") == "medication_setup" } ?: store.prepareMedication(JSONObject())
    private var step = data.optInt("setup_step", SetupChoices.firstMissingStep(data)).coerceIn(0,5)
    private var returnToReview = false
    private var group = "All"
    private var strengthValues = data.optJSONArray("setup_strength_values")?.let { rows -> (0 until rows.length()).map{ rows.getString(it) }.toMutableList() } ?: mutableListOf<String>()
    private var strengthUnit = data.optString("setup_strength_unit", "mg")
    private var customStrength = data.optBoolean("setup_custom_strength",false)
    private val white = Color.rgb(245,246,247)
    private val muted = Color.rgb(157,163,170)
    private val blue = Color.rgb(67,129,242)
    private val panel = Color.rgb(34,37,41)
    private lateinit var body: LinearLayout
    private fun dp(n: Int) = (n*a.resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float=16f, color: Int=white, bold: Boolean=false)=TextView(a).apply {
        text=value;textSize=size;setTextColor(color);typeface=Typeface.create("sans-serif",if(bold)Typeface.BOLD else Typeface.NORMAL);setLineSpacing(dp(3).toFloat(),1f)
    }
    private fun gap(n: Int=16){body.addView(Space(a),LinearLayout.LayoutParams(1,dp(n)))}
    private fun choice(title: String, selected: Boolean=false, action: ()->Unit)=Button(a).apply {
        text=if(selected)"✓  $title" else title;contentDescription=title;isAllCaps=false;textSize=18f;setTextColor(white)
        gravity=Gravity.CENTER_VERTICAL or Gravity.START;minimumHeight=dp(64);setPadding(dp(20),dp(14),dp(20),dp(14))
        background=GradientDrawable().apply{setColor(if(selected)Color.rgb(34,65,111)else panel);cornerRadius=dp(10).toFloat();if(selected)setStroke(dp(2),blue)}
        setOnClickListener{action()};layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(10)}
    }
    private fun persist(){data.put("setup_step",step);store.updateDraft(data)}
    private fun go(n: Int){step=n.coerceIn(0,5);persist();repaint()}
    private fun next(){go(if(returnToReview && MedicationLogic.missing(data).isEmpty())5 else step+1);returnToReview=false}
    private fun title(question: String, hint: String){gap(16);body.addView(label(question,28f,bold=true));gap(10);body.addView(label(hint,16f,muted));gap(12)}
    private fun continueButton(enabled:Boolean=true){body.addView(choice("Continue"){next()}.apply{isEnabled=enabled;alpha=if(enabled)1f else .4f})}
    fun render(target: LinearLayout){
        body=target
        body.addView(label("STEP ${step+1} OF 6",12f,muted,true))
        body.addView(ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal).apply{max=6;progress=step+1;progressTintList=ColorStateList.valueOf(blue)},LinearLayout.LayoutParams(-1,dp(6)).apply{topMargin=dp(10)})
        when(step){0->medication();1->strength();2->amount();3->frequency();4->times();else->review()}
        gap(16)
        body.addView(choice(if(step==0)"Keep draft and close"else"Back"){if(step==0)exit()else go(step-1)})
    }
    private fun medication(){
        title("Which medication do you take?","Tap the name on your label. You can change any answer before saving.")
        val filters=LinearLayout(a)
        for(g in listOf("All","A–F","G–L","M–R","S–Z"))filters.addView(choice(g,group==g){group=g;repaint()}.apply{textSize=12f;setPadding(0,dp(8),0,dp(8));gravity=Gravity.CENTER},LinearLayout.LayoutParams(0,dp(56),1f).apply{marginEnd=dp(4)})
        body.addView(filters)
        val list=MedicationCatalog.all().sortedBy{it.getString("medication_name")}.filter{item->
            val first=item.getString("medication_name").first().uppercaseChar()
            when(group){"A–F"->first in 'A'..'F';"G–L"->first in 'G'..'L';"M–R"->first in 'M'..'R';"S–Z"->first in 'S'..'Z';else->true}
        }
        for(item in list)body.addView(choice(item.getString("medication_name")+"\n"+item.getString("generic_name"),data.optString("catalog_id")==item.getString("catalog_id")){
            data=SetupChoices.medication(data,item);customStrength=false;strengthValues.clear();strengthUnit="mg";go(1)
        })
        continueButton(data.optString("medication_name").isNotBlank())
        body.addView(choice("Medication not listed · ask the assistant"){persist();voice()})
    }
    private fun strength(){
        val name=data.optString("medication_name")
        title("Which strength is on your label?","$name · match the strength printed on your bottle or package. We will ask how many you take next.")
        val options=MedicationCatalog.get(data.optString("catalog_id"))?.optJSONArray("strength_options")
        if(options!=null && options.length()>0 && !customStrength){
            for(i in 0 until options.length()) {val option=options.getString(i);body.addView(choice(option,data.optString("strength")==option){data.put("strength",option).put("setup_custom_strength",false);persist();next()})}
            body.addView(choice("Different strength on my label"){customStrength=true;data.put("setup_custom_strength",true);strengthValues.clear();data.remove("strength");persist();repaint()})
        } else {
            val catalog=MedicationCatalog.get(data.optString("catalog_id"))
            val count=((catalog?.optString("generic_name") ?: data.optString("generic_name")).count{it=='/'}+1).coerceIn(1,3)
            if(strengthValues.size!=count){
                strengthValues=MutableList(count){i->strengthValues.getOrNull(i).orEmpty()}
                updateStrength()
            }
            body.addView(label(if(count==1)"Tap the number and unit to match your label." else "Your label shows $count numbers. Match them in the same order, from left to right.",16f,muted))
            body.addView(label("The number choices let you copy your label; they are not dose recommendations.",14f,muted))
            for(i in strengthValues.indices){body.addView(choice("${if(strengthValues.size==1)"Strength on label"else listOf("First number", "Second number", "Third number")[i]}: ${strengthValues[i].ifBlank{"Choose"}}"){
                numberPicker(if(count==1)"Choose strength on label"else"Choose ${listOf("first","second","third")[i]} number"){value->strengthValues[i]=value;updateStrength();repaint()}
            })}
            body.addView(choice("Units: $strengthUnit"){select("Choose label units",listOf("mg","mcg","mg/mL","mg/24h","%")){strengthUnit=it;updateStrength();repaint()}})
        }
        if(data.optString("strength").isNotBlank()){gap(12);body.addView(label("Selected: "+data.getString("strength"),18f,bold=true))}
        continueButton(data.optString("strength").isNotBlank())
    }
    private fun updateStrength(){
        if(strengthValues.all{it.isNotBlank()})data.put("strength",strengthValues.joinToString(" / ")+" "+strengthUnit)else data.remove("strength")
        data.put("setup_strength_values",org.json.JSONArray(strengthValues)).put("setup_strength_unit",strengthUnit)
        persist()
    }
    private fun amount(){
        val unit=data.optString("setup_amount_unit").ifBlank{SetupChoices.suggestedUnit(data)}
        title(if(unit in listOf("capsule","tablet","patch"))"How many ${unit}s per dose?"else"What amount do you use each time?","Keep this separate from strength. Choose the amount in your own medication instructions.")
        body.addView(choice("Unit: $unit"){select("Choose the amount unit",listOf("capsule","tablet","patch","mL","drop","puff","mg","mL/hour","dose")){data.put("setup_amount_unit",it);data.remove("dose_amount");persist();repaint()}})
        val numbers=if(unit=="tablet")listOf("0.5","1","1.5","2","2.5","3","4")else listOf("1","2","3","4","5","6")
        for(n in numbers){val value=SetupChoices.amount(n,unit);body.addView(choice(value,data.optString("dose_amount")==value){data.put("dose_amount",value);persist();next()})}
        body.addView(choice("Choose a different amount"){numberPicker("Choose amount per dose"){value->data.put("dose_amount",SetupChoices.amount(value,unit));persist();next()}})
        continueButton(data.optString("dose_amount").isNotBlank())
    }
    private fun frequency(){
        title("How often do you take it?","Choose your existing instructions. You will pick exact times on the next screen if you use fixed times.")
        for(n in 1..6){val value=if(n==1)"Once a day"else"$n times a day";body.addView(choice(value,data.optString("frequency")==value){setFrequency(value,n)})}
        for(value in listOf("As needed","Continuous use","Once a week"))body.addView(choice(value,data.optString("frequency")==value){setFrequency(value,0)})
        body.addView(choice("More times per day"){select("How many times a day?",(7..12).map{it.toString()}){setFrequency("$it times a day",it.toInt())}})
        body.addView(choice("At an hourly interval"){select("Every how many hours?",(1..24).map{it.toString()}){setFrequency("Every $it hours",0)}})
        continueButton(data.optString("frequency").isNotBlank())
    }
    private fun setFrequency(value:String,count:Int){
        if(data.optString("frequency")!=value){data.put("frequency",value).put("setup_daily_count",count).put("schedule","");data.remove("setup_selected_times")}
        persist();next()
    }
    private fun selectedTimes():MutableMap<Int,LocalTime>{
        val result=mutableMapOf<Int,LocalTime>();val obj=data.optJSONObject("setup_selected_times")
        if(obj!=null)for(key in obj.keys())result[key.toInt()]=LocalTime.parse(obj.getString(key))
        else MedicationLogic.plannedTimes(data.optString("schedule")).forEachIndexed{i,t->result[i]=t}
        return result
    }
    private fun times(){
        title("Do you use fixed times?","Tap each time to choose it. Or continue with no fixed times. Planned times do not send reminder notifications yet.")
        val selected=selectedTimes();val count=data.optInt("setup_daily_count",0).takeIf{it>0}?:data.optInt("setup_time_count",selected.size.coerceAtLeast(1))
        for(i in 0 until count)body.addView(choice("Dose ${i+1}: "+(selected[i]?.format(DateTimeFormatter.ofPattern("h:mm a"))?:"Choose time")){
            timePicker(selected[i]){t->selected[i]=t;val obj=JSONObject();for((index,value)in selected)obj.put(index.toString(),value.toString());data.put("setup_selected_times",obj);persist();repaint()}
        })
        if(data.optInt("setup_daily_count",0)==0 && count<12)body.addView(choice("Add another planned time"){data.put("setup_time_count",count+1);persist();repaint()})
        body.addView(choice("Use these times",false){try{
            require(selected.size==count){"Choose every time shown, or select no fixed times."}
            data.put("schedule",SetupChoices.schedule(selected.values.toList()));persist();next()
        }catch(e:Exception){error(e.message)}}.apply{isEnabled=selected.size==count;alpha=if(isEnabled)1f else .4f})
        body.addView(choice("No fixed times · continue"){data.put("schedule","");data.remove("setup_selected_times");persist();next()})
    }
    private fun review(){
        title("Does this look right?","Tap any answer to change it. This setup will be reused when you log future doses.")
        val rows=listOf(Triple("Medication","medication_name",0),Triple("Strength per unit","strength",1),Triple("Each dose","dose_amount",2),Triple("How often","frequency",3),Triple("Planned times","schedule",4))
        for((label,key,target)in rows){val value=if(key=="schedule")MedicationLogic.plannedTimes(data.optString(key)).joinToString(", "){it.format(DateTimeFormatter.ofPattern("h:mm a"))}.ifBlank{"No fixed times"}else data.optString(key).ifBlank{"Not selected"}
            body.addView(choice("$label\n$value"){returnToReview=true;go(target)})}
        body.addView(choice("Save medication",true){try{val checked=MedicationLogic.profile(data,data);save(checked)}catch(e:Exception){error(e.message)}}.apply{isEnabled=MedicationLogic.missing(data).isEmpty()})
    }
    private fun select(title:String,values:List<String>,chosen:(String)->Unit){AlertDialog.Builder(a).setTitle(title).setItems(values.toTypedArray()){_,i->chosen(values[i])}.setNegativeButton("Cancel",null).show()}
    private fun numberPicker(title:String,chosen:(String)->Unit){
        val common=listOf("0.125","0.25","0.375","0.5","0.75","1","1.5","2","2.5","3","4","5","6","8","10","12.5","20","25","35","37.5","50","52.5","70","75","87.5","95","100","140","145","200","210","245","250","280","350","500","1000")
        AlertDialog.Builder(a).setTitle(title).setItems((common+"Choose another number").toTypedArray()){_,i->if(i<common.size)chosen(common[i])else{
            val layout=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(8),dp(20),dp(8))}
            layout.addView(label("Select the whole number and decimal part. No keyboard is needed.",15f,muted))
            val wheels=LinearLayout(a).apply{gravity=Gravity.CENTER}
            val whole=NumberPicker(a).apply{minValue=0;maxValue=9999;wrapSelectorWheel=false;descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS}
            val fraction=NumberPicker(a).apply{minValue=0;maxValue=999;setFormatter{".%03d".format(it)};descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS;wrapSelectorWheel=false}
            wheels.addView(whole);wheels.addView(fraction);layout.addView(wheels)
            AlertDialog.Builder(a).setTitle(title).setView(layout).setPositiveButton("Use this number"){_,_->
                val value=java.math.BigDecimal(whole.value).add(java.math.BigDecimal(fraction.value).movePointLeft(3))
                if(value.signum()>0)chosen(value.stripTrailingZeros().toPlainString())else error("Choose a number greater than zero.")
            }.setNegativeButton("Cancel",null).show()
        }}.setNegativeButton("Cancel",null).show()
    }
    private fun timePicker(previous:LocalTime?,chosen:(LocalTime)->Unit){
        val picker=TimePicker(a,null,0,R.style.TapTimePicker).apply{setIs24HourView(false);hour=previous?.hour?:12;minute=previous?.minute?:0;descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS}
        fun block(view:android.view.View){if(view is EditText){view.isFocusable=false;view.showSoftInputOnFocus=false};if(view is ViewGroup)for(i in 0 until view.childCount)block(view.getChildAt(i))}
        block(picker)
        AlertDialog.Builder(a).setTitle("Choose planned time").setView(picker).setPositiveButton("Use this time"){_,_->chosen(LocalTime.of(picker.hour,picker.minute))}.setNegativeButton("Cancel",null).show()
    }
    private fun error(message:String?){AlertDialog.Builder(a).setTitle("Please review").setMessage(message?:"Choose the matching value from your label.").setPositiveButton("OK",null).show()}
}
