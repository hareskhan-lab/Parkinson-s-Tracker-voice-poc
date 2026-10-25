package com.hareskhan.parkinsonvoicepoc
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class HealthLedgerTest{
    private fun row(id:String,kind:String="steps",at:Long=500)=JSONObject().put("id",id).put("kind",kind).put("start_ms",at).put("origin",id.substringBefore(':'))
    @Test fun reimportReplacesTheSameSourceIdAndPreservesOtherData(){
        val initial=JSONObject().put("name","Hares").put("rhythm_entries","unchanged")
        val first=HealthLedger.replace(initial,"steps",1,1000,listOf(row("samsung:one").put("summary","10")))
        val next=HealthLedger.replace(first,"steps",1,1000,listOf(row("samsung:one").put("summary","20")))
        assertEquals(1,HealthLedger.rows(next).size);assertEquals("20",HealthLedger.rows(next).single().getString("summary"))
        assertEquals("unchanged",next.getString("rhythm_entries"));assertFalse(initial.has("health_imports"))
    }
    @Test fun refreshClearsDeletedIntervalsButKeepsOtherTypesAndOlderRecords(){
        var data=HealthLedger.replace(JSONObject(),"steps",1,2000,listOf(row("samsung:new"),row("fitbit:old",at=1500)))
        data=HealthLedger.replace(data,"sleep",1,1000,listOf(row("samsung:sleep","sleep")))
        data=HealthLedger.replace(data,"steps",1,1000,emptyList())
        assertEquals(setOf("fitbit:old","samsung:sleep"),HealthLedger.rows(data).map{it.getString("id")}.toSet())
    }
}
