package com.altam.trade
import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class ReminderReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  val title=intent.getStringExtra("title")?:"تذكير حساب"
  val detail=intent.getStringExtra("detail")?:"حان موعد متابعة الحساب"
  val id=intent.getIntExtra("rid",title.hashCode())
  val manager=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  ensureChannel(context)
  val open=PendingIntent.getActivity(context,id,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val n=NotificationCompat.Builder(context,"ledger_alarm").setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title).setContentText(detail).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM).setFullScreenIntent(open,true).setContentIntent(open).setAutoCancel(true).build()
  try{NotificationManagerCompat.from(context).notify(id,n)}catch(_:SecurityException){}
 }
 companion object{
  private const val CHANNEL_ID="ledger_alarm"
  private fun selectedSound(c:Context):Uri?{
   val stored=c.getSharedPreferences("altam_settings",0).getString("alert_sound_uri",null)
   return when{stored==null->RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);stored.isBlank()->null;else->Uri.parse(stored)}
  }
  private fun ensureChannel(c:Context){
   if(Build.VERSION.SDK_INT>=26){
    val manager=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if(manager.getNotificationChannel(CHANNEL_ID)==null){
     val sound=selectedSound(c)
     manager.createNotificationChannel(NotificationChannel(CHANNEL_ID,"تنبيهات الحسابات",NotificationManager.IMPORTANCE_HIGH).apply{
      description="مواعيد متابعة أرصدة العملاء"
      setSound(sound,AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
     })
    }
   }
  }
  fun recreateChannel(c:Context){
   if(Build.VERSION.SDK_INT>=26){
    val manager=c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    manager.deleteNotificationChannel(CHANNEL_ID)
   }
   ensureChannel(c)
  }
  fun schedule(c:Context,r:Reminder){val i=Intent(c,ReminderReceiver::class.java).putExtra("rid",r.id).putExtra("title",r.title).putExtra("detail",r.detail);val p=PendingIntent.getBroadcast(c,r.id,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE);val a=c.getSystemService(Context.ALARM_SERVICE) as AlarmManager;if(Build.VERSION.SDK_INT>=31&&!a.canScheduleExactAlarms())a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,r.at,p) else a.setAlarmClock(AlarmManager.AlarmClockInfo(r.at,p),p)}
  fun cancel(c:Context,r:Reminder){val i=Intent(c,ReminderReceiver::class.java);val p=PendingIntent.getBroadcast(c,r.id,i,PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?:return;(c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(p);p.cancel()}
 }
}
