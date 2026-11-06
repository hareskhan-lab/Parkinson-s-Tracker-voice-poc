package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VoiceProposalTest {
    @Test fun clearStateIsHighConfidenceWithSeverities() {
        val p = VoiceProposals.build(JSONObject().put("state", "off").put("confidence", "high").put("tremor", 3).put("speech", 9))
        assertEquals("off", p.getString("state")); assertEquals("high", p.getString("confidence"))
        assertEquals(3, p.getJSONObject("severity").getInt("tremor")); assertFalse(p.getJSONObject("severity").has("speech"))
        assertEquals("voice", p.getString("source"))
    }
    @Test fun unsureOrUnknownFallsBackToTapChoices() {
        assertEquals("low", VoiceProposals.build(JSONObject().put("state", "unsure").put("confidence", "high")).getString("confidence"))
        assertEquals("low", VoiceProposals.build(JSONObject().put("state", "on").put("confidence", "low")).getString("confidence"))
        assertEquals("unsure", VoiceProposals.build(JSONObject().put("state", "wobbly")).getString("state"))
    }
    @Test fun proposingNeverSaves() {
        VoiceProposals.propose(JSONObject().put("state", "on"))
        assertNotNull(VoiceProposals.pending); VoiceProposals.pending = null
    }
}
