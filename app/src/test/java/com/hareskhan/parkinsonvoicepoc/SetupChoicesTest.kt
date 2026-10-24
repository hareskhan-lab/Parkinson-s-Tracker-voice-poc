package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime

class SetupChoicesTest {
    @Test fun changingMedicationClearsOldStrengthAmountAndSchedule() {
        val old=MedicationLogic.profile(JSONObject().put("catalog_id","crexont").put("strength","70 / 280 mg")
            .put("dose_amount","2 capsules").put("frequency","3 times a day").put("schedule","08:00, 14:00, 20:00"))
        val next=SetupChoices.medication(old,MedicationCatalog.get("sinemet")!!)
        for(key in listOf("strength","dose_amount","frequency","schedule","strength_components")) assertFalse(next.has(key))
        assertEquals("Sinemet",next.getString("medication_name"))
        assertEquals("70 / 280 mg",old.getString("strength"))
    }
    @Test fun reselectingSameMedicationPreservesAnswersForReview() {
        val old=JSONObject().put("catalog_id","crexont").put("strength","70 / 280 mg").put("dose_amount","2 capsules")
        val next=SetupChoices.medication(old,MedicationCatalog.get("crexont")!!)
        assertEquals("70 / 280 mg",next.getString("strength"));assertEquals("2 capsules",next.getString("dose_amount"))
    }
    @Test fun amountSelectionsKeepNumberAndUnitSeparateFromStrength() {
        assertEquals("1 capsule",SetupChoices.amount("1","capsule"))
        assertEquals("2 capsules",SetupChoices.amount("2.0","capsule"))
        assertEquals("0.5 tablets",SetupChoices.amount("0.5","tablet"))
        assertEquals("0.125 mL",SetupChoices.amount("0.125","mL"))
        assertEquals("2 mL/hour",SetupChoices.amount("2","mL/hour"))
        for(value in listOf("0","-1","not-a-number")){try{SetupChoices.amount(value,"capsule");fail("Invalid amount accepted")}catch(_:IllegalArgumentException){}}
    }
    @Test fun noSetupAnswerOrTimeIsInvented() {
        val picked=SetupChoices.medication(JSONObject(),MedicationCatalog.get("crexont")!!)
        assertEquals(1,SetupChoices.firstMissingStep(picked))
        assertFalse(picked.has("strength"));assertFalse(picked.has("dose_amount"));assertFalse(picked.has("schedule"))
        picked.put("strength","70 / 280 mg");assertEquals(2,SetupChoices.firstMissingStep(picked))
        picked.put("dose_amount","2 capsules");assertEquals(3,SetupChoices.firstMissingStep(picked))
        picked.put("frequency","3 times a day");assertEquals(5,SetupChoices.firstMissingStep(picked))
        assertEquals("",SetupChoices.schedule(emptyList()))
    }
    @Test fun chosenTimesRemainExactAndDuplicatesCannotSilentlyDisappear() {
        assertEquals("08:15, 16:45",SetupChoices.schedule(listOf(LocalTime.of(16,45),LocalTime.of(8,15))))
        try{SetupChoices.schedule(listOf(LocalTime.NOON,LocalTime.NOON));fail("Duplicate time accepted")}catch(_:IllegalArgumentException){}
    }
}
