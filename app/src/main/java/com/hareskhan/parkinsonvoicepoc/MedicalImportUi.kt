package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.text.InputType
import android.widget.*
import org.json.JSONObject

class MedicalImportUi(private val a:Activity,private val store:EntryStore,private val redraw:()->Unit){
    companion object{const val PICK_FILE=61}
    private fun label(s:String,size:Float=17f)=TextView(a).apply{text=s;textSize=size;setTextColor(Color.rgb(231,236,239));setPadding(8,16,8,16)}
    private fun action(s:String,fn:()->Unit)=Button(a).apply{text=s;isAllCaps=false;minHeight=(56*a.resources.displayMetrics.density).toInt();setOnClickListener{fn()}}
    fun render(body:LinearLayout){
        body.addView(label("MyChart medications",25f))
        body.addView(label("Direct MyChart sign-in is not available in this test build. You can import a supported medication export below. Your MyChart password is never entered in this app."))
        body.addView(label("For now, import a FHIR R4 JSON medication export if your provider offers one. PDF, screenshots and C-CDA XML are not supported by this reader. Import creates a review inbox and does not change your saved medications or reminders."))
        body.addView(action("Import medication file"){
            try{a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/json","application/fhir+json","text/plain")),PICK_FILE)}
            catch(_:Exception){error("A file picker is not available on this device.")}
        })
        val inbox=store.medicationInbox()
        body.addView(label("Medication review inbox",22f))
        if(inbox.isEmpty())body.addView(label("No imported medications awaiting review."))
        for(e in inbox)body.addView(action("${e.optString("medication_name")}\nReview imported medication"){review(e)})
    }
    fun readFile(uri:Uri){
        Thread{
            try{
                val bytes=a.contentResolver.openInputStream(uri)?.use{input->
                    val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                    while(out.size()<=5*1024*1024){val n=input.read(buffer);if(n<0)break;out.write(buffer,0,n)}
                    out.toByteArray()}?:throw IllegalArgumentException("Could not open this file.")
                require(bytes.size<=5*1024*1024){"Choose a JSON file smaller than 5 MB."}
                val rows=MedicalImport.parse(String(bytes,Charsets.UTF_8))
                a.runOnUiThread{if(!a.isDestroyed){
                    if(rows.isEmpty())error("No supported active medication requests or statements were found. Your existing data is unchanged.")
                    else AlertDialog.Builder(a).setTitle("Review this medication export").setMessage("Confirm this is your own export. ${rows.size} active medications will be added to a review inbox. Saved medications and reminders are unchanged until you review and save each item.")
                        .setPositiveButton("Add to inbox"){_,_->try{store.importMedications(rows);redraw()}catch(_:Exception){error("Could not save the imported list.")}}
                        .setNegativeButton("Cancel",null).show()
                }}
            }catch(e:Exception){a.runOnUiThread{if(!a.isDestroyed)error(e.message?:"Could not read this FHIR JSON file.")}}
        }.start()
    }
    private fun review(e:JSONObject){
        val form=LinearLayout(a).apply{orientation=LinearLayout.VERTICAL;setPadding(24,12,24,12)}
        form.addView(label("Imported name: ${e.optString("medication_name")}\nSource instructions: ${e.optString("instructions").ifBlank{"Not supplied"}}"))
        form.addView(label("Copy strength, amount and frequency from your current label. The import does not infer these from the name. Planned times and reminders stay off until you set them separately.",15f))
        val fields=linkedMapOf<String,EditText>()
        for((key,title)in listOf("medication_name" to "Medication name","strength" to "Strength per capsule / tablet","dose_amount" to "Amount taken each time","frequency" to "Frequency")){
            form.addView(label(title,15f));val input=EditText(a).apply{textSize=18f;setSingleLine();inputType=InputType.TYPE_CLASS_TEXT;if(key=="medication_name")setText(e.optString(key))};fields[key]=input;form.addView(input)
        }
        val dialog=AlertDialog.Builder(a).setTitle("Review medication").setView(ScrollView(a).apply{addView(form)})
            .setPositiveButton("Save medication",null).setNegativeButton("Cancel",null).setNeutralButton("Remove from inbox",null).create()
        dialog.setOnShowListener{
            dialog.getButton(-1).setOnClickListener{
                try{
                    val draft=JSONObject().put("notes","Imported FHIR ${e.optString("resource_type")}. Reported instructions: ${e.optString("instructions")}")
                    for((key,value)in fields)draft.put(key,value.text.toString().trim())
                    val checked=MedicationLogic.profile(draft)
                    require(MedicationLogic.missing(checked).isEmpty()){"Complete name, strength, amount and frequency before saving."}
                    val duplicate=store.medications().any{it.optString("medication_name").equals(checked.optString("medication_name"),true)}
                    fun save(){try{store.saveImportedMedication(checked,e.getString("import_id"));dialog.dismiss();redraw()}catch(ex:Exception){error(ex.message?:"Could not save medication.")}}
                    AlertDialog.Builder(a).setTitle(if(duplicate)"A medication with this name is already saved"else"Save this medication?")
                        .setMessage("${checked.getString("medication_name")}\n${checked.getString("strength")} · ${checked.getString("dose_amount")}\n${checked.getString("frequency")}\n"+(if(duplicate)"This adds a separate medication. Your existing setup stays unchanged."else"Review against your current label. No reminders are enabled."))
                        .setPositiveButton(if(duplicate)"Add separate medication"else"Confirm save"){_,_->save()}.setNegativeButton("Review again",null).show()
                }catch(ex:Exception){error(ex.message?:"Please review the medication fields.")}
            }
            dialog.getButton(-3).setOnClickListener{try{store.removeImportedMedication(e.getString("import_id"));dialog.dismiss();redraw()}catch(_:Exception){error("Could not remove this item.")}}
        };dialog.show()
    }
    private fun error(s:String){AlertDialog.Builder(a).setTitle("Medication import").setMessage(s).setPositiveButton("OK",null).show()}
}
