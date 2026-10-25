package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.json.JSONArray
import java.net.URI

/** Public Rush configuration verified against SMART discovery and FHIR metadata 2026-10-25. */
object RushAccess {
    const val FHIR="https://epicproxy.rush.edu/fhir-prd/api/FHIR/R4"
    const val DISCOVERY="$FHIR/.well-known/smart-configuration"
    const val AUTHORIZE="https://epicproxy.rush.edu/fhir-prd/oauth2/authorize"
    const val TOKEN="https://epicproxy.rush.edu/fhir-prd/oauth2/token"
    const val SCOPE="launch/patient patient/MedicationRequest.read patient/Medication.read"
    fun redirect(packageName:String):String {
        require(packageName in listOf("com.hareskhan.parkinsonvoicepoc","com.hareskhan.parkinsonvoicepoc.preview"))
        return "$packageName:/oauth2redirect/rush"
    }
    fun patientId(raw:String):String {
        require(Regex("[A-Za-z0-9.-]{1,64}").matches(raw)){"Rush did not return a valid patient context."}
        return raw
    }
    fun validateDiscovery(data:JSONObject){
        require(data.optString("authorization_endpoint")==AUTHORIZE && data.optString("token_endpoint")==TOKEN){"Rush connection settings changed. An app update is required."}
        fun values(key:String):List<String>{val a=data.optJSONArray(key)?:JSONArray();return (0 until a.length()).map{a.optString(it)}}
        require("S256" in values("code_challenge_methods_supported") && "client-public" in values("capabilities") && "context-standalone-patient" in values("capabilities")){"Rush is not advertising the required native-app connection."}
    }
    fun trustedFhirUrl(raw:String):String {
        val u=URI(raw);val base=URI(FHIR)
        require(u.scheme=="https" && u.host.equals(base.host,true) && u.port in listOf(-1,443) && u.rawUserInfo==null && u.rawFragment==null){"An untrusted medication link was rejected."}
        val path=u.rawPath.orEmpty().lowercase()
        require(!path.contains("%2e") && !path.contains("%2f") && !path.contains("%5c") && !path.contains("\\") && !u.path.split('/').contains("..")){"An unsafe medication link was rejected."}
        require(u.path.startsWith(base.path+"/")){"The medication link is outside Rush’s FHIR service."}
        return u.toASCIIString()
    }
    fun nextUrl(current:String,next:String):String{
        val base=URI(trustedFhirUrl(current))
        // Java URI.resolve drops the last path segment for a query-only reference.
        val resolved=if(next.startsWith("?"))base.toASCIIString().substringBefore('?')+next else base.resolve(next).toString()
        return trustedFhirUrl(resolved)
    }
    fun medicationUrl(reference:String):String {
        val value=if(reference.startsWith("Medication/"))"$FHIR/$reference"else reference
        val safe=trustedFhirUrl(value);val u=URI(safe)
        require(u.rawQuery==null && Regex("${URI(FHIR).path}/Medication/[A-Za-z0-9.-]{1,64}").matches(u.path)){"The medication reference cannot be resolved safely."}
        return safe
    }
    fun validateSubject(resource:JSONObject,patient:String){
        val reference=resource.optJSONObject("subject")?.optString("reference").orEmpty()
        require(reference=="Patient/$patient" || reference=="$FHIR/Patient/$patient"){"A medication response did not match the patient selected at Rush."}
    }
}
