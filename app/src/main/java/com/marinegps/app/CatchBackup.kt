package com.marinegps.app
import org.json.JSONArray
internal fun validateCatchEntries(a:JSONArray):JSONArray{
 require(a.length()<=10000)
 val ids=mutableSetOf<String>()
 for(i in 0 until a.length()){
 val o=a.getJSONObject(i)
 require(o.getString("id").length in 1..100&&ids.add(o.getString("id")))
 require(o.getString("species").length in 1..100&&o.getLong("time")>=0)
 val count=o.getInt("count")
 require(count>=0 && o.getDouble("count")==count.toDouble())
 if(o.has("effortMin"))require(o.getInt("effortMin") in 1..1440 && o.getInt("effortMin").toDouble()==o.getDouble("effortMin"))
 if(o.has("pressureHpa"))require(o.getDouble("pressureHpa") in 800.0..1100.0)
 if(o.has("depthM"))require(o.getInt("depthM") in 1..1000)
 if(o.has("conditions"))validateConditions(o.getJSONObject("conditions"),o.getLong("time")/1000)
 require(o.optString("method").length<=100)
 if(count==0)require((o.has("effortMin") || o.optBoolean("unmeasured")) &&
     (o.optString("weight").isBlank() || o.optString("weight").toDoubleOrNull()==0.0))
 val weight=o.optString("weight");require(weight.isBlank()||weight.toDoubleOrNull()?.let{it.isFinite()&&it>=0}==true)
 require(o.optString("bait").length<=100&&o.optString("note").length<=500)
 if(o.has("lat")||o.has("lon"))require(validCoordinates(o.getDouble("lat"),o.getDouble("lon")))
 }
 return a
}
