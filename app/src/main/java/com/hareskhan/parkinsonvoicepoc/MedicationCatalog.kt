package com.hareskhan.parkinsonvoicepoc

import org.json.JSONArray
import org.json.JSONObject

/** Reference names only: the user confirms their product, strength, amount and schedule. */
object MedicationCatalog {
    const val reviewed = "2026-10-23"
    const val source = "https://www.apdaparkinson.org/living-with-parkinsons-disease/treatment-medication/medication/"
    const val crexontSource = "https://dailymed.nlm.nih.gov/dailymed/lookup.cfm?setid=095a08b6-b0b8-4f88-b759-67e8b87287a0"
    private val names = listOf(
        "Crexont" to "carbidopa / levodopa extended-release capsules",
        "Sinemet" to "carbidopa / levodopa tablets",
        "Sinemet CR" to "carbidopa / levodopa controlled-release tablets",
        "Parcopa" to "carbidopa / levodopa orally disintegrating tablets",
        "Rytary" to "carbidopa / levodopa extended-release capsules",
        "Duopa" to "carbidopa / levodopa enteral suspension",
        "Vyalev" to "foscarbidopa / foslevodopa infusion",
        "Inbrija" to "levodopa inhalation powder",
        "Stalevo" to "carbidopa / levodopa / entacapone tablets",
        "Mirapex" to "pramipexole tablets", "Mirapex ER" to "pramipexole extended-release tablets",
        "Requip" to "ropinirole tablets", "Requip XL" to "ropinirole extended-release tablets",
        "Neupro" to "rotigotine patch", "Apokyn" to "apomorphine injection",
        "Onapgo" to "apomorphine infusion", "Juvmo" to "tavapadon tablets",
        "Comtan" to "entacapone tablets", "Tasmar" to "tolcapone tablets", "Ongentys" to "opicapone capsules",
        "Eldepryl" to "selegiline capsules", "Zelapar" to "selegiline orally disintegrating tablets",
        "Azilect" to "rasagiline tablets", "Xadago" to "safinamide tablets",
        "Amantadine" to "amantadine", "Gocovri" to "amantadine extended-release capsules",
        "Nourianz" to "istradefylline tablets", "Artane" to "trihexyphenidyl tablets", "Cogentin" to "benztropine tablets"
    )
    fun all(): List<JSONObject> = names.map { (name, generic) -> MedicationStrengths.attach(JSONObject()
        .put("catalog_id", name.lowercase().replace(" ", "-"))
        .put("medication_name", name).put("generic_name", generic)
        .put("source_url", if (name == "Crexont") crexontSource else source)
        .put("strength_options", if (name == "Crexont") JSONArray(listOf("35 / 140 mg", "52.5 / 210 mg", "70 / 280 mg", "87.5 / 350 mg")) else JSONArray())) }
    fun get(id: String) = all().find { it.optString("catalog_id") == id }
    fun search(query: String): List<JSONObject> {
        val q = query.trim().lowercase()
        return all().filter { q.isBlank() || it.optString("medication_name").lowercase().contains(q) ||
            it.optString("generic_name").lowercase().contains(q) }
    }
}
