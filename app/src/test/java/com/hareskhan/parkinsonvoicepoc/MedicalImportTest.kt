package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class MedicalImportTest{
    private fun med(id:String="rx1",patient:String="Patient/one")=JSONObject().put("resourceType","MedicationRequest").put("id",id).put("status","active")
        .put("subject",JSONObject().put("reference",patient)).put("medicationCodeableConcept",JSONObject().put("text","Crexont 70 / 280 mg"))
        .put("dosageInstruction",JSONArray().put(JSONObject().put("text","Follow current label; every 5 hours during the day")))
    private fun bundle(vararg rows:JSONObject)=JSONObject().put("resourceType","Bundle").put("entry",JSONArray(rows.map{JSONObject().put("resource",it)})).toString()
    @Test fun importPreservesInstructionsWithoutGuessingDoseOrTakenTime(){
        val row=MedicalImport.parse(bundle(med())).single()
        assertEquals("Crexont 70 / 280 mg",row.getString("medication_name"))
        assertTrue(row.getString("instructions").contains("every 5 hours"))
        for(key in listOf("strength","dose_amount","frequency","schedule","taken_at_ms","dose_reminders"))assertFalse(row.has(key))
    }
    @Test fun identicalExportHasStableInboxIdentity(){
        val a=MedicalImport.parse(bundle(med())).single();val b=MedicalImport.parse(bundle(med())).single()
        assertEquals(a.getString("import_id"),b.getString("import_id"))
        assertEquals(1,MedicalImport.parse(bundle(med(),med("other-id"))).size)
    }
    @Test fun inactiveAndDoNotPerformAndUnknownModifierRecordsAreExcluded(){
        for(row in listOf(med().put("status","stopped"),med().put("status","on-hold"),med().put("doNotPerform",true),med().put("modifierExtension",JSONArray().put(JSONObject().put("url","unknown"))))){
            assertTrue(MedicalImport.parse(bundle(row)).isEmpty())
        }
    }
    @Test fun referencesResolveOnlyInsideTheSelectedFile(){
        val prescription=med().apply{remove("medicationCodeableConcept");put("medicationReference",JSONObject().put("reference","Medication/m1"))}
        val medication=JSONObject().put("resourceType","Medication").put("id","m1").put("code",JSONObject().put("text","Carbidopa / levodopa"))
        assertEquals("Carbidopa / levodopa",MedicalImport.parse(bundle(prescription,medication)).single().getString("medication_name"))
        prescription.put("medicationReference",JSONObject().put("reference","https://example.invalid/Medication/m1"))
        assertTrue(MedicalImport.parse(bundle(prescription)).isEmpty())
    }
    @Test(expected=IllegalArgumentException::class) fun multiplePatientsAreRejected(){MedicalImport.parse(bundle(med(),med("rx2","Patient/two")))}
    @Test fun statementIsSupportedButAdministrationIsNotAListImport(){
        val statement=med().put("resourceType","MedicationStatement");assertEquals(1,MedicalImport.parse(statement.toString()).size)
        assertTrue(MedicalImport.parse(med().put("resourceType","MedicationAdministration").toString()).isEmpty())
    }
}
