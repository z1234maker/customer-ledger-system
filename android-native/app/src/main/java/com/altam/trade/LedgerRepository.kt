package com.altam.trade
import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

data class Account(val key:String,val name:String,val balance:Double?,val currency:String,val number:String?,val changed:Boolean=false,val previousBalance:Double?=null,val changeAmount:Double?=null)
data class Reminder(val id:Int,val title:String,val detail:String,val at:Long)

class LedgerRepository(context:Context) {
 private val prefs=EncryptedSharedPreferences.create(context,"altam_secure",MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
 private val endpoint="https://ydzmvcqpudymulwxftly.supabase.co/functions/v1/ledger-sync"
 private val publicKey="sb_publishable_tzB3tjLFR1vvCafPLTiiPg_nNlavsfA"
 fun connected()=!prefs.getString("session",null).isNullOrBlank()
 fun shouldNotifyForImport(date:String?):Boolean { if(date.isNullOrBlank()) return false; val old=prefs.getString("last_import_date",null); prefs.edit().putString("last_import_date",date).apply(); return old!=null && old!=date }
 private suspend fun request(method:String,body:JSONObject?=null,auth:Boolean=false)=withContext(Dispatchers.IO) {
  val c=URL(endpoint).openConnection() as HttpURLConnection
  try {
   c.requestMethod=method;c.connectTimeout=15000;c.readTimeout=20000
   c.setRequestProperty("apikey",publicKey);c.setRequestProperty("Content-Type","application/json")
   if(!auth)c.setRequestProperty("x-ledger-session",prefs.getString("session","")?:"")
   if(body!=null){c.doOutput=true;c.outputStream.use{it.write(body.toString().toByteArray())}}
   val code=c.responseCode;val stream=if(code in 200..299)c.inputStream else c.errorStream
   val result=JSONObject(stream.bufferedReader().use{it.readText()})
   if(code !in 200..299) error(result.optString("error","تعذر الاتصال بقاعدة البيانات"))
   result
  } finally { c.disconnect() }
 }
 suspend fun refreshNotificationSettings():JSONObject? = withContext(Dispatchers.IO) {
  val url=URL("https://ydzmvcqpudymulwxftly.supabase.co/rest/v1/app_notification_settings?id=eq.1&select=daily_enabled,daily_hours,daily_messages")
  val c=url.openConnection() as HttpURLConnection
  try {
   c.requestMethod="GET";c.connectTimeout=12000;c.readTimeout=15000
   c.setRequestProperty("apikey",publicKey);c.setRequestProperty("Accept","application/json")
   val code=c.responseCode
   if(code !in 200..299) return@withContext null
   val rows=JSONArray(c.inputStream.bufferedReader().use{it.readText()})
   if(rows.length()==0) null else rows.getJSONObject(0)
  } finally { c.disconnect() }
 }
 suspend fun loadOpenNotifications():JSONArray = withContext(Dispatchers.IO) {
  val url=URL("https://ydzmvcqpudymulwxftly.supabase.co/rest/v1/app_notifications?select=id,title,body,display_once&order=priority.desc,created_at.desc")
  val c=url.openConnection() as HttpURLConnection
  try {
   c.requestMethod="GET";c.connectTimeout=12000;c.readTimeout=15000
   c.setRequestProperty("apikey",publicKey);c.setRequestProperty("Accept","application/json")
   val code=c.responseCode
   if(code !in 200..299) JSONArray() else JSONArray(c.inputStream.bufferedReader().use{it.readText()})
  } finally { c.disconnect() }
 }

 suspend fun authorize(code:String){val r=request("POST",JSONObject().put("action","authorize").put("access_code",code),true);prefs.edit().putString("session",r.getString("session_token")).apply()}
 suspend fun load():Triple<List<Account>,Set<String>,String?> {
  val r=request("GET");val a=mutableListOf<Account>();val f=mutableSetOf<String>()
  val rows=r.optJSONArray("accounts")?:JSONArray()
  for(i in 0 until rows.length()){val x=rows.getJSONObject(i);a.add(Account(x.optString("account_key"),x.optString("customer_name"),if(x.isNull("balance")) null else x.optDouble("balance"),x.optString("currency","YER"),x.optString("account_number").ifBlank{null},x.optBoolean("changed_since_previous"),if(x.isNull("previous_balance")) null else x.optDouble("previous_balance"),if(x.isNull("change_amount")) null else x.optDouble("change_amount")))}
  val ps=r.optJSONArray("preferences")?:JSONArray();val blocked=mutableSetOf<String>()
  for(i in 0 until ps.length()){val x=ps.getJSONObject(i);val key=x.optString("account_key");if(x.optBoolean("is_favorite"))f.add(key);if(x.optBoolean("is_blocked"))blocked.add(key)}
  a.removeAll { it.key in blocked }
  val importedOn=if(rows.length()>0) rows.getJSONObject(0).optString("imported_on").ifBlank{null} else null
  return Triple(a,f,importedOn)
 }
 suspend fun importSnapshot(snapshot:PdfLedgerSnapshot,sourceFile:String):JSONObject {
  val rows=JSONArray()
  snapshot.accounts.forEach { account ->
   rows.put(JSONObject()
    .put("account_key",account.key)
    .put("account_number",account.number ?: JSONObject.NULL)
    .put("customer_name",account.name)
    .put("balance",account.balance ?: JSONObject.NULL)
    .put("currency",account.currency))
  }
  val body=JSONObject()
   .put("accounts",rows)
   .put("preferences",JSONArray())
   .put("imported_on",snapshot.importedOn)
   .put("source_file",sourceFile)
  return request("POST",body)
 }
 suspend fun setFavorite(key:String,isFavorite:Boolean) { request("POST",JSONObject().put("action","favorite").put("account_key",key).put("is_favorite",isFavorite)) }

}
