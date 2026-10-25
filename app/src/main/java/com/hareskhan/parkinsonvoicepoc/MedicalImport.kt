package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.json.JSONArray
import java.security.MessageDigest

/** Reads FHIR R4 JSON only. Never fetches referenced URLs, guesses a dose or marks a dose taken. */
object MedicalImport {
    private fun objects(a:JSONArray?)=(0 until (a?.length()?:0)).mapNotNull{a?.optJSONObject(it)}
    private fun concept(c:JSONObject?):String=c?.optString("text").orEmpty().ifBlank{
        objects(c?.optJSONArray("coding")).firstNotNullOfOrNull{it.optString("display").takeIf(String::isNotBlank)}.orEmpty()
    }
    fun parse(text:String):List<JSONObject>{
        require(text.toByteArray().size<=5*1024*1024){"Choose a FHIR JSON file smaller than 5 MB."}
        val root=JSONObject(text)
        val records=if(root.optString("resourceType")=="Bundle")objects(root.optJSONArray("entry")).mapNotNull{it.optJSONObject("resource")}else listOf(root)
        require(records.size<=10000){"This export contains too many resources."}
        require(records.count{it.optString("resourceType")=="Patient"}<=1){"Choose an export for one patient only."}
        val candidates=records.filter{it.optString("resourceType") in listOf("MedicationRequest","MedicationStatement")}
        val subjects=candidates.mapNotNull{it.optJSONObject("subject")?.optString("reference")?.takeIf(String::isNotBlank)}.distinct()
        require(subjects.size<=1){"This file references multiple patients. Choose an export for one person."}
        val references=mutableMapOf<String,JSONObject>()
        if(root.optString("resourceType")=="Bundle")for(e in objects(root.optJSONArray("entry"))){
            val r=e.optJSONObject("resource")?:continue
            val id=r.optString("id");if(id.isNotBlank())references[r.optString("resourceType")+"/"+id]=r
            e.optString("fullUrl").takeIf(String::isNotBlank)?.let{references[it]=r}
        }
        return candidates.filter{it.optString("status")=="active" && !it.optBoolean("doNotPerform") && (it.optJSONArray("modifierExtension")?.length()?:0)==0}.mapNotNull{r->
            val ref=r.optJSONObject("medicationReference")
            val reference=ref?.optString("reference").orEmpty()
            val medication=if(reference.startsWith("#"))objects(r.optJSONArray("contained")).firstOrNull{it.optString("id")==reference.drop(1) && it.optString("resourceType")=="Medication"}else references[reference]
            val name=concept(r.optJSONObject("medicationCodeableConcept")).ifBlank{concept(medication?.optJSONObject("code"))}.ifBlank{ref?.optString("display").orEmpty()}
            if(name.isBlank())return@mapNotNull null
            val dosage=r.optJSONArray("dosageInstruction")?:r.optJSONArray("dosage")
            val instructions=objects(dosage).mapNotNull{it.optString("text").takeIf(String::isNotBlank)}.joinToString("\n")
            val key=listOf(name.lowercase(),subjects.firstOrNull().orEmpty(),dosage?.toString().orEmpty()).joinToString("|")
            val id=MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString(""){"%02x".format(it)}
            JSONObject().put("import_id",id).put("medication_name",name.take(1000)).put("instructions",instructions.take(4000))
                .put("resource_type",r.optString("resourceType")).put("status","active").put("imported_at",System.currentTimeMillis())
        }.distinctBy{it.getString("import_id")}
    }
}
