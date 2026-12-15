package com.altam.trade
import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class ReminderReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent){
  val title=intent.getStringExtra("title")?:"تذكير حساب"
  val detail=intent.getStringExtra("detail")?:"حان موعد متابعة الحساب"
  val id=intent.getIntExtra("rid",title.hashCode())
  val sound=RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
  val manager=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(NotificationChannel("ledger_alarm","تنبيهات الحسابات",NotificationManager.IMPORTANCE_HIGH).apply{description="مواعيد متابعة أرصدة العملاء";setSound(sound,AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())})
  val open=PendingIntent.getActivity(context,id,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val n=NotificationCompat.Builder(context,"ledger_alarm").setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title).setContentText(detail).setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM).setSound(sound).setFullScreenIntent(open,true).setContentIntent(open).setAutoCancel(true).build()
  try{NotificationManagerCompat.from(context).notify(id,n)}catch(_:SecurityException){}
 }
 companion object{
  fun schedule(c:Context,r:Reminder){val i=Intent(c,ReminderReceiver::class.java).putExtra("rid",r.id).putExtra("title",r.title).putExtra("detail",r.detail);val p=PendingIntent.getBroadcast(c,r.id,i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE);val a=c.getSystemService(Context.ALARM_SERVICE) as AlarmManager;if(Build.VERSION.SDK_INT>=31&&!a.canScheduleExactAlarms())a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,r.at,p) else a.setAlarmClock(AlarmManager.AlarmClockInfo(r.at,p),p)}
  fun cancel(c:Context,r:Reminder){val i=Intent(c,ReminderReceiver::class.java);val p=PendingIntent.getBroadcast(c,r.id,i,PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?:return;(c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(p);p.cancel()}
 }
}
