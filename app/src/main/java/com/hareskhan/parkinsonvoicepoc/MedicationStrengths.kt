package com.hareskhan.parkinsonvoicepoc

import org.json.JSONArray
import org.json.JSONObject

/** US label strengths per product/form, not daily doses. Sources reviewed 2026-10-23.
 * A historical brand label is not a claim that the brand is currently stocked.
 * Missing or different labels go to assisted entry, never a generic strength number list.
 */
object MedicationStrengths {
    private fun label(id:String)="https://dailymed.nlm.nih.gov/dailymed/drugInfo.cfm?setid=$id"
    private data class Product(val unit:String,val values:List<String>,val source:String)
    private fun mg(vararg values:String)=values.map{"$it mg"}
    private val products=mapOf(
        "crexont" to Product("capsule",mg("35 / 140","52.5 / 210","70 / 280","87.5 / 350"),label("095a08b6-b0b8-4f88-b759-67e8b87287a0")),
        "sinemet" to Product("tablet",mg("10 / 100","25 / 100","25 / 250"),label("9b17b028-964a-473c-823d-81423535bd66")),
        "sinemet-cr" to Product("tablet",mg("25 / 100","50 / 200"),label("69e575b9-f8a5-494f-b736-2520ef505cb0")),
        "parcopa" to Product("tablet",mg("10 / 100","25 / 100","25 / 250"),label("e1ff4c1f-5d6f-44a6-a0f6-d7ca2a94adb9")),
        "rytary" to Product("capsule",mg("23.75 / 95","36.25 / 145","48.75 / 195","61.25 / 245"),label("6c1f7cd4-de56-45c1-a734-5e77b4aeb6f7")),
        "stalevo" to Product("tablet",mg("12.5 / 50 / 200","18.75 / 75 / 200","25 / 100 / 200","31.25 / 125 / 200","37.5 / 150 / 200","50 / 200 / 200"),label("53c488d8-4146-7563-8021-d90c931d1a95")),
        "duopa" to Product("mL/hour",listOf("4.63 / 20 mg/mL"),label("7066d371-dc6a-0d6f-7bed-e5dd4ee912da")),
        "vyalev" to Product("mL/hour",listOf("12 / 240 mg/mL"),label("28e806e4-951c-40a9-9f0c-d0929caf054c")),
        "inbrija" to Product("capsule",mg("42"),label("a906f8e1-6e1c-480a-8276-c01bc65dd3be")),
        "mirapex" to Product("tablet",mg("0.125","0.25","0.5","0.75","1","1.5"),label("b5504316-3907-444c-b604-ec9a18cdcd6d")),
        "mirapex-er" to Product("tablet",mg("0.375","0.75","1.5","2.25","3","3.75","4.5"),"https://www.accessdata.fda.gov/drugsatfda_docs/label/2024/022421s023lbl.pdf"),
        "requip" to Product("tablet",mg("0.25","0.5","1","2","3","4","5"),"https://www.accessdata.fda.gov/drugsatfda_docs/label/2008/020658s018s020s021lbl.pdf"),
        "requip-xl" to Product("tablet",mg("2","4","6","8","12"),label("2deb758c-659e-4e5a-a087-0e9c422f2fe1")),
        "neupro" to Product("patch",listOf("1","2","3","4","6","8").map{"$it mg/24h"},label("939e28c5-f3a9-42c0-9a2d-8d471d82a6e0")),
        "apokyn" to Product("mL",listOf("10 mg/mL"),label("3235535d-9ef9-4657-8b2a-176a807d091c")),
        "onapgo" to Product("mL/hour",listOf("98 mg / 20 mL (4.9 mg/mL)"),label("f3552b6e-5ae7-4993-aa1a-e399c4a7080a")),
        "juvmo" to Product("tablet",mg("0.25","1","5","10","15"),label("1ae6df6e-6ca0-420f-bec9-effa7acdd085")),
        "comtan" to Product("tablet",mg("200"),label("3b45ebd7-ca36-b691-fea2-652858a5c590")),
        "tasmar" to Product("tablet",mg("100"),label("a0e47a9d-78e7-4523-983a-aa259f221736")),
        "ongentys" to Product("capsule",mg("25","50"),label("a511a531-112e-43f8-a43f-5334b0efe979")),
        "eldepryl" to Product("capsule",mg("5"),label("23c4481f-d150-40c6-addb-b3e454ca914f")),
        "zelapar" to Product("tablet",mg("1.25"),label("380d7717-2a79-42f3-a712-efe5e7696ba0")),
        "azilect" to Product("tablet",mg("0.5","1"),label("a40d0e73-3f9f-4b01-979d-402c9cdaeb60")),
        "xadago" to Product("tablet",mg("50","100"),label("c4d65f28-983f-42b4-bb23-023ae0fe81b2")),
        "gocovri" to Product("capsule",mg("68.5","137"),label("82ff865f-78f3-4c94-b6a9-727a54944b28")),
        "nourianz" to Product("tablet",mg("20","40"),label("a7d008cb-b273-4049-a5d2-9c6902910d58")),
        "artane" to Product("tablet",mg("2","5"),label("83608c13-509d-448b-8559-5f5e8a9a0d75")),
        "cogentin" to Product("tablet",mg("0.5","1","2"),label("c19664aa-a797-4192-b5f3-e906a7cac048"))
    )
    private fun choice(value:String,unit:String,source:String,form:String=unit,display:String=value)=JSONObject()
        .put("label",display).put("strength",value).put("amount_unit",unit).put("dosage_form",form).put("source_url",source)
    fun choices(id:String):List<JSONObject> {
        if(id=="amantadine")return listOf(
            choice("100 mg","capsule",label("609dc911-1e9d-4ebd-b64b-f44054e5582e"),"capsule","100 mg · capsule"),
            choice("100 mg","tablet",label("63d9d4aa-5f92-45b0-98d0-d6ec38b727cb"),"tablet","100 mg · tablet"),
            choice("50 mg / 5 mL","mL",label("6311b46b-23cc-40c1-93c2-f7c92606386f"),"oral solution","50 mg / 5 mL · liquid"))
        val p=products[id]?:return emptyList()
        return p.values.map{choice(it,p.unit,p.source)}
    }
    fun attach(item:JSONObject):JSONObject {
        val choices=choices(item.getString("catalog_id"))
        return item.put("strength_choices",JSONArray(choices))
            .put("strength_options",JSONArray(choices.map{it.getString("strength")}.distinct()))
            .put("strengths_reviewed","2026-10-23")
    }
}
