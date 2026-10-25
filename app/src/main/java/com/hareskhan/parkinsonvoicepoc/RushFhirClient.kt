package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Foreground, read-only import. The bearer token is in memory and never follows redirects. */
class RushFhirClient(private val token:String,private val patient:String,private val cancelled:()->Boolean={false},
    private val fetch:(String,String)->JSONObject={url,bearer->json(url,bearer)}){
    init{RushAccess.patientId(patient);require(token.isNotBlank())}
    companion object {
        fun json(url:String,bearer:String?=null):JSONObject{
            if(bearer!=null)RushAccess.trustedFhirUrl(url)else require(url==RushAccess.DISCOVERY){"Unexpected discovery URL"}
            val connection=URL(url).openConnection() as HttpURLConnection
            try{
                connection.instanceFollowRedirects=false;connection.connectTimeout=15000;connection.readTimeout=20000
                connection.requestMethod="GET";connection.setRequestProperty("Accept","application/fhir+json, application/json")
                if(bearer!=null)connection.setRequestProperty("Authorization","Bearer $bearer")
                val code=connection.responseCode
                require(code==200){when(code){401,403->"Rush did not allow this medication request. Please sign in again or finish app registration.";else->"Rush medication request failed (HTTP $code). Please retry later."}}
                val bytes=connection.inputStream.use{input->val out=java.io.ByteArrayOutputStream();val chunk=ByteArray(8192)
                    while(out.size()<=5*1024*1024){val n=input.read(chunk);if(n<0)break;out.write(chunk,0,n)};out.toByteArray()}
                require(bytes.size<=5*1024*1024){"Rush returned a response larger than the supported import size."}
                return JSONObject(String(bytes,Charsets.UTF_8))
            }finally{connection.disconnect()}
        }
    }
    fun medications():List<JSONObject>{
        val collected=mutableListOf<JSONObject>();val embedded=mutableMapOf<String,JSONObject>();val visited=mutableSetOf<String>()
        var next:String?="${RushAccess.FHIR}/MedicationRequest?patient=$patient&status=active&_count=100"
        while(next!=null){
            check(!cancelled()){ "Import cancelled." };require(visited.size<20 && visited.add(next)){"Rush returned an unsupported page sequence."}
            val current=RushAccess.trustedFhirUrl(next);val bundle=fetch(current,token)
            require(bundle.optString("resourceType")=="Bundle"){"Rush did not return a medication list."}
            val rows=bundle.optJSONArray("entry")?:JSONArray()
            for(i in 0 until rows.length()){
                val entry=rows.optJSONObject(i)?:continue;val resource=entry.optJSONObject("resource")?:continue
                when(resource.optString("resourceType")){
                    "MedicationRequest"->{
                        RushAccess.validateSubject(resource,patient)
                        collected.add(JSONObject(resource.toString()).put("subject",JSONObject().put("reference","Patient/$patient")))
                    }
                    "Medication"->{val id=resource.optString("id");if(id.isNotBlank())embedded["Medication/$id"]=resource}
                }
            }
            require(collected.size<=1000){"The medication list is too large for this import. Nothing was saved."}
            val links=bundle.optJSONArray("link")?:JSONArray()
            val nextLinks=(0 until links.length()).mapNotNull{links.optJSONObject(it)}.filter{it.optString("relation")=="next"}
            require(nextLinks.size<=1){"Rush returned ambiguous pagination links."}
            next=nextLinks.singleOrNull()?.getString("url")?.let{RushAccess.nextUrl(current,it)}
        }
        val references=collected.filter{it.optString("status")=="active"}.mapNotNull{it.optJSONObject("medicationReference")?.optString("reference")?.takeIf{r->r.isNotBlank() && !r.startsWith("#")}}.distinct()
        require(references.size<=200){"This list contains too many medication details for a single import."}
        val entries=JSONArray(collected.map{JSONObject().put("resource",it)})
        for(reference in references){
            check(!cancelled()){ "Import cancelled." }
            val url=RushAccess.medicationUrl(reference)
            val local="Medication/"+java.net.URI(url).path.substringAfterLast('/')
            val medication=embedded[local]?:fetch(url,token)
            require(medication.optString("resourceType")=="Medication" && medication.optString("id")==local.substringAfter('/')){"Rush returned an unexpected medication detail."}
            entries.put(JSONObject().put("fullUrl",reference).put("resource",medication))
        }
        val candidates=MedicalImport.parse(JSONObject().put("resourceType","Bundle").put("entry",entries).toString())
        return candidates.map{JSONObject(it.toString()).put("source","Rush MyChart")}
    }
}
