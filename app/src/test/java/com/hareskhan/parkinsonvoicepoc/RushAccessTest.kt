package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class RushAccessTest {
    private fun rx(id:String="p1",medication:String="Medication/m1")=JSONObject().put("resourceType","MedicationRequest").put("id","rx1").put("status","active")
        .put("subject",JSONObject().put("reference","Patient/$id")).put("medicationReference",JSONObject().put("reference",medication))
        .put("dosageInstruction",JSONArray().put(JSONObject().put("text","Current label instructions")))
    private fun bundle(vararg rows:JSONObject)=JSONObject().put("resourceType","Bundle").put("entry",JSONArray(rows.map{JSONObject().put("resource",it)}))
    @Test fun httpTransportRejectsUntrustedUrlsBeforeOpeningAConnection(){
        try{RushFhirClient.json("https://evil.example/steal","synthetic-token");fail("Bearer transport accepted an untrusted URL")}catch(_:IllegalArgumentException){}
        try{RushFhirClient.json("https://evil.example/discovery");fail("Unpinned discovery accepted")}catch(_:IllegalArgumentException){}
    }
    @Test fun patientIdCannotInjectSearchParameters(){
        for(id in listOf("p1&status=all","Patient/p1","../other","","p 1")){
            try{RushAccess.patientId(id);fail("Invalid ID accepted")}catch(_:IllegalArgumentException){}
        };assertEquals("ePatient-1.2",RushAccess.patientId("ePatient-1.2"))
    }
    @Test fun nextLinksNeverSendBearerToAnotherOriginOrService(){
        for(url in listOf("https://evil.example/FHIR/R4/MedicationRequest","http://epicproxy.rush.edu/fhir-prd/api/FHIR/R4/MedicationRequest","https://epicproxy.rush.edu.evil.example/fhir-prd/api/FHIR/R4/MedicationRequest","https://user@epicproxy.rush.edu/fhir-prd/api/FHIR/R4/MedicationRequest","${RushAccess.FHIR}/../Patient/p1","${RushAccess.FHIR}/%2e%2e/Patient/p1","https://epicproxy.rush.edu/other/MedicationRequest")){
            try{RushAccess.trustedFhirUrl(url);fail("Unsafe URL accepted")}catch(_:Exception){}
        }
        assertEquals("${RushAccess.FHIR}/MedicationRequest?page=2",RushAccess.nextUrl("${RushAccess.FHIR}/MedicationRequest?patient=p1","?page=2"))
    }
    @Test fun discoveryMustRemainPinnedAndSupportPkce(){
        val d=JSONObject().put("authorization_endpoint",RushAccess.AUTHORIZE).put("token_endpoint",RushAccess.TOKEN).put("code_challenge_methods_supported",JSONArray(listOf("S256")))
            .put("capabilities",JSONArray(listOf("client-public","context-standalone-patient")))
        RushAccess.validateDiscovery(d)
        d.put("token_endpoint","https://evil.example/token")
        try{RushAccess.validateDiscovery(d);fail("Changed endpoint accepted")}catch(_:IllegalArgumentException){}
    }
    @Test fun importResolvesMedicationAndRetainsOnlyReviewCandidates(){
        val requests=mutableListOf<String>()
        val client=RushFhirClient("synthetic-token","p1",fetch={url,token->
            requests.add(url);assertEquals("synthetic-token",token)
            if(url.contains("MedicationRequest?"))bundle(rx())else JSONObject().put("resourceType","Medication").put("id","m1").put("code",JSONObject().put("text","Crexont"))
        })
        val result=client.medications().single();assertEquals("Crexont",result.getString("medication_name"));assertEquals("Rush MyChart",result.getString("source"));assertEquals(2,requests.size)
        assertFalse(result.has("taken_at_ms"));assertFalse(result.has("dose_reminders"));assertFalse(result.has("strength"))
    }
    @Test fun aDifferentPatientIsRejectedBeforeReadingMoreDetails(){
        var reads=0
        try{RushFhirClient("synthetic-token","p1",fetch={_,_->reads++;bundle(rx("p2"))}).medications();fail("Wrong patient accepted")}
        catch(_:IllegalArgumentException){}
        assertEquals(1,reads)
    }
    @Test fun maliciousPaginationIsRejectedBeforeSecondHttpCall(){
        var reads=0
        val response=bundle().put("link",JSONArray().put(JSONObject().put("relation","next").put("url","https://evil.example/steal")))
        try{RushFhirClient("synthetic-token","p1",fetch={_,_->reads++;response}).medications();fail("Cross-origin page accepted")}
        catch(_:IllegalArgumentException){}
        assertEquals(1,reads)
    }
    @Test fun validPaginationKeepsTheSearchPathAndNormalizesPatientReferences(){
        val requests=mutableListOf<String>()
        val first=bundle(rx()).put("link",JSONArray().put(JSONObject().put("relation","next").put("url","?page=2")))
        val secondRx=rx(medication="Medication/m2").put("subject",JSONObject().put("reference","${RushAccess.FHIR}/Patient/p1"))
        val client=RushFhirClient("synthetic-token","p1",fetch={url,_->
            requests.add(url)
            when{
                url.endsWith("?page=2")->bundle(secondRx)
                url.contains("MedicationRequest?")->first
                else->JSONObject().put("resourceType","Medication").put("id",url.substringAfterLast('/')).put("code",JSONObject().put("text",if(url.endsWith("m1"))"Medication one"else"Medication two"))
            }
        })
        assertEquals(2,client.medications().size)
        assertEquals("${RushAccess.FHIR}/MedicationRequest?page=2",requests[1])
    }
    @Test fun cancelledImportMakesNoHttpRequests(){
        var reads=0
        try{RushFhirClient("synthetic-token","p1",cancelled={true},fetch={_,_->reads++;bundle()}).medications();fail("Cancelled import continued")}
        catch(_:IllegalStateException){}
        assertEquals(0,reads)
    }
}
