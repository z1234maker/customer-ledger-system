package com.altam.trade
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray

class BootReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  if(intent.action!=Intent.ACTION_BOOT_COMPLETED)return
  AutoNudgeReceiver.schedule(context)
  try{
   val raw=context.getSharedPreferences("altam_reminders",0).getString("items","[]")?:"[]"
   val rows=JSONArray(raw)
   for(i in 0 until rows.length()){
    val x=rows.getJSONObject(i)
    val r=Reminder(x.getInt("id"),x.getString("title"),x.getString("detail"),x.getLong("at"))
    if(r.at>System.currentTimeMillis())ReminderReceiver.schedule(context,r)
   }
  }catch(_:Exception){}
 }
}
