package com.hareskhan.parkinsonvoicepoc

import org.json.JSONArray
import org.json.JSONObject

object HealthLedger{
    fun rows(data:JSONObject):List<JSONObject>{val a=data.optJSONArray("health_imports")?:JSONArray();return (0 until a.length()).map{JSONObject(a.getJSONObject(it).toString())}}
    fun replace(data:JSONObject,kind:String,start:Long,end:Long,rows:List<JSONObject>):JSONObject{
        require(kind in listOf("steps","heart","sleep","exercise") && start<end)
        val incoming=rows.map{JSONObject(it.toString()).apply{require(getString("kind")==kind && getString("id").isNotBlank() && getLong("start_ms")>0)}}.distinctBy{it.getString("id")}
        val ids=incoming.map{it.getString("id")}.toSet()
        val keep=rows(data).filter{it.getString("id") !in ids && !(it.getString("kind")==kind && it.getLong("start_ms") in start until end)}
        return JSONObject(data.toString()).put("health_imports",JSONArray(keep+incoming))
    }
}
