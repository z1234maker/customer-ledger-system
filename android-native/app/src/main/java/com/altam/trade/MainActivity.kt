package com.altam.trade
import android.Manifest
import android.app.*
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.core.app.NotificationCompat
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale

private val ink=Color(0xFF172A40);private val gold=Color(0xFFC7A35A);private val red=Color(0xFFB54A4A);private val green=Color(0xFF16856B)
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{AltamApp()}}}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AltamApp(){
 val c= LocalContext.current;val repo= remember{LedgerRepository(c)};val scope= rememberCoroutineScope()
 var accounts by remember{mutableStateOf(listOf<Account>())};var favorites by remember{mutableStateOf(setOf<String>())}
 var reminders by remember{mutableStateOf(readReminders(c))};var query by remember{mutableStateOf("")};var tab by remember{mutableIntStateOf(0)}
 var code by remember{mutableStateOf("")};var error by remember{mutableStateOf("")};var info by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var now by remember{mutableLongStateOf(System.currentTimeMillis())}
 var showPermissionDialog by remember{mutableStateOf(false)}
 var showSettings by remember{mutableStateOf(false)}
 var menuExpanded by remember{mutableStateOf(false)}
 var alertSoundUri by remember{mutableStateOf(readAlertSound(c))}
 val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){showPermissionDialog=needsSpecialPermissions(c)}
 val ringtonePicker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
  if(result.resultCode==android.app.Activity.RESULT_OK){
   val picked=if(Build.VERSION.SDK_INT>=33) result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI,Uri::class.java) else result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
   alertSoundUri=picked?.toString() ?: ""
   c.getSharedPreferences("altam_settings",0).edit().putString("alert_sound_uri",alertSoundUri).apply()
   ReminderReceiver.recreateChannel(c)
  }
 }
 val pdfPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
  if(uri!=null){
   if(!repo.connected()){error="اربط الدفتر برمز الوصول أولاً قبل استيراد الكشف";info=""}
   else scope.launch{
    busy=true;error="";info="جارٍ قراءة الكشف ومزامنة الحسابات…"
    try{
     val snapshot=withContext(Dispatchers.IO){PdfLedgerImporter.parse(c,uri)}
     val result=repo.importSnapshot(snapshot,sourceDisplayName(c,uri))
     val loaded=repo.load();accounts=loaded.first;favorites=loaded.second
     info="اكتملت المزامنة: "+result.optInt("added_count")+" حساب جديد، "+result.optInt("changed_count")+" رصيد متغير، "+result.optInt("unchanged_count")+" دون تغيير. الإجمالي "+snapshot.accounts.size+" حساب بتاريخ "+snapshot.importedOn+". الحسابات الأخرى والمفضلة محفوظة."
     error=""
     if(repo.shouldNotifyForImport(loaded.third))showImportNotification(c,accounts.size,loaded.third)
    }catch(e:Exception){info="";error=e.message?: "تعذرت قراءة أو مزامنة ملف PDF"}
    busy=false
   }
  }
 }
 LaunchedEffect(Unit){
  if(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
   notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
  }else showPermissionDialog=needsSpecialPermissions(c)
 }
 LaunchedEffect(Unit){while(true){now=System.currentTimeMillis();delay(1000)}}
 LaunchedEffect(Unit){if(repo.connected())try{val x=repo.load();accounts=x.first;favorites=x.second;if(repo.shouldNotifyForImport(x.third))showImportNotification(c,accounts.size,x.third)}catch(e:Exception){error=e.message?:"تعذر التحميل"}}
 val shown=accounts.filter{a->(if(query.isNotBlank()) true else when(tab){0->(a.balance?:0.0)<0;1->(a.balance?:0.0)>0;2->a.key in favorites;else->false})&&(query.isBlank()||listOf(a.name,a.currency,a.balance?.toString()?: "",a.number?:"").any{it.contains(query,true)})}.sortedWith(compareByDescending<Account>{it.changed}.thenBy{it.name})
 CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { MaterialTheme(colorScheme=lightColorScheme(primary=ink,secondary=gold,background=Color(0xFFF3F5F7))){
 Scaffold(topBar={TopAppBar(
  navigationIcon={if(showSettings)IconButton(onClick={showSettings=false}){Icon(Icons.Default.ArrowBack,"رجوع")}},
  title={Column{Text(if(showSettings)"إعدادات التنبيه" else "التام للتجارة",fontWeight=FontWeight.Bold);Text(if(showSettings)"اختيار صوت التذكيرات" else "إدارة ومتابعة أرصدة العملاء",fontSize=12.sp,color=Color.Gray)}},
  actions={
   if(!showSettings) IconButton(enabled=repo.connected()&&!busy,onClick={pdfPicker.launch(arrayOf("application/pdf"))}){Icon(Icons.Default.UploadFile,"استيراد كشف PDF")}
   if(!showSettings) IconButton(enabled=repo.connected()&&!busy,onClick={scope.launch{busy=true;try{val x=repo.load();accounts=x.first;favorites=x.second;if(repo.shouldNotifyForImport(x.third))showImportNotification(c,accounts.size,x.third);error="";info=""}catch(e:Exception){error=e.message?:"تعذر التحديث"};busy=false}}){Icon(Icons.Default.Sync,"تحديث")}
   Box { IconButton(onClick={menuExpanded=true}){Icon(Icons.Default.MoreVert,"المزيد")}
    DropdownMenu(expanded=menuExpanded,onDismissRequest={menuExpanded=false}){
     DropdownMenuItem(text={Text("إعدادات أصوات التنبيه")},leadingIcon={Icon(Icons.Default.Notifications,null)},onClick={menuExpanded=false;showSettings=true})
    }
   }
  }
 )},bottomBar={if(!showSettings)NavigationBar{listOf("المدين","الدائن","المفضلة","التنبيهات").forEachIndexed{i,s->NavigationBarItem(selected=tab==i,onClick={tab=i},icon={Icon(listOf(Icons.Default.TrendingDown,Icons.Default.TrendingUp,Icons.Default.Star,Icons.Default.Notifications)[i],null)},label={Text(s)})}}}){pad->
 Column(Modifier.fillMaxSize().padding(pad).padding(horizontal=16.dp)){
  if(showSettings){
   AlertSoundSettings(
    selectedUri=alertSoundUri,
    onChoose={
     val intent=Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply{
      putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM)
      putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,"اختر صوت تنبيه التام للتجارة")
      putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT,true)
      putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,true)
      putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,alertSoundUri?.takeIf{it.isNotBlank()}?.let{Uri.parse(it)})
     }
     ringtonePicker.launch(intent)
    },
    onSilent={
     alertSoundUri=""
     c.getSharedPreferences("altam_settings",0).edit().putString("alert_sound_uri","").apply()
     ReminderReceiver.recreateChannel(c)
    },
    onPreview={
     val uri=alertSoundUri?.takeIf{it.isNotBlank()}?.let{Uri.parse(it)} ?: if(alertSoundUri==null) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) else null
     uri?.let{RingtoneManager.getRingtone(c,it)?.play()}
    }
   )
  }else{
  if(showPermissionDialog) AlertDialog(
   onDismissRequest={showPermissionDialog=false},
   title={Text("إكمال إعداد التنبيهات",fontWeight=FontWeight.Bold)},
   text={Text("لضمان وصول تنبيهات متابعة العملاء، اسمح بالإشعارات والمنبهات الدقيقة. الظهور فوق التطبيقات اختياري ويمكن تفعيله عند الحاجة.")},
   confirmButton={
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
     if(Build.VERSION.SDK_INT>=31 && !(c.getSystemService(android.content.Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms())
      OutlinedButton(onClick={showPermissionDialog=false;c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+c.packageName)))},modifier=Modifier.fillMaxWidth()){Text("السماح بالمنبهات الدقيقة")}
     if(!Settings.canDrawOverlays(c))
      OutlinedButton(onClick={showPermissionDialog=false;c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+c.packageName)))},modifier=Modifier.fillMaxWidth()){Text("السماح بالظهور فوق التطبيقات (اختياري)")}
     TextButton(onClick={showPermissionDialog=false},modifier=Modifier.align(Alignment.End)){Text("لاحقاً")}
    }
   }
  )
  Spacer(Modifier.height(8.dp));OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("بحث باسم العميل أو العملة أو الرصيد")},leadingIcon={Icon(Icons.Default.Search,null)})
  if(error.isNotBlank())Text(error,color=red,modifier=Modifier.padding(6.dp))
  if(info.isNotBlank())Text(info,color=green,modifier=Modifier.padding(6.dp))
  if(!repo.connected()){
   Card(Modifier.fillMaxWidth().padding(top=12.dp),colors=CardDefaults.cardColors(containerColor=Color.White)){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
    Text("ربط قاعدة البيانات الحالية",fontWeight=FontWeight.Bold,fontSize=18.sp);Text("أدخل رمز الوصول الحالي للدفتر. لا يُحفظ الرمز الأصلي؛ تحفظ جلسة الجهاز مشفرة.")
    OutlinedTextField(code,{code=it},Modifier.fillMaxWidth(),label={Text("رمز الوصول")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),singleLine=true)
    Button(onClick={scope.launch{busy=true;try{repo.authorize(code.trim());code="";val x=repo.load();accounts=x.first;favorites=x.second;repo.shouldNotifyForImport(x.third);error=""}catch(e:Exception){error=e.message?:"تعذر الربط"};busy=false}},enabled=!busy&&code.length>=32,modifier=Modifier.fillMaxWidth()){Text(if(busy)"جارٍ الربط…" else "ربط الدفتر")}
   }}
  }else if(tab==3){ReminderPanel(reminders,now,onDelete={r->ReminderReceiver.cancel(c,r);reminders=reminders.filterNot{it.id==r.id};writeReminders(c,reminders)},onEdit={r->editReminder(c,r){updated->ReminderReceiver.cancel(c,r);reminders=reminders.map{if(it.id==r.id)updated else it};writeReminders(c,reminders);ReminderReceiver.schedule(c,updated)}})}
  else{
   Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween){Text(listOf("الحسابات المدينة","الحسابات الدائنة","الحسابات المفضلة")[tab],fontSize=18.sp,fontWeight=FontWeight.Bold);Text(shown.size.toString()+" حساب",color=Color.Gray)}
   LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=20.dp)){items(shown,key={it.key}){a->
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=Color.White),elevation=CardDefaults.cardElevation(2.dp)){Column(Modifier.padding(16.dp)){
     Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth()){Text(a.name,fontWeight=FontWeight.Bold,fontSize=17.sp,modifier=Modifier.weight(1f));Text(if(a.balance==null)"غير محدد" else if(a.balance<0)"مدين" else if(a.balance>0)"دائن" else "متوازن",color=if((a.balance?:0.0)<0)red else green)}
     Text(money(a.balance)+" "+a.currency,fontSize=23.sp,fontWeight=FontWeight.Bold,color=ink)
     if(a.changed) {
      Text("متغير بعد التحديث",color=gold,fontWeight=FontWeight.Bold,fontSize=12.sp,modifier=Modifier.padding(top=4.dp))
      if(a.previousBalance!=null) Text("الرصيد السابق: "+money(a.previousBalance)+" "+a.currency+"  •  "+(if((a.changeAmount?:0.0)>0)"زيادة " else if((a.changeAmount?:0.0)<0)"انخفاض " else "تعديل ")+money(a.changeAmount),color=Color.Gray,fontSize=12.sp)
      else Text("حساب جديد في هذا التحديث",color=Color.Gray,fontSize=12.sp)
     }
     if(!a.number.isNullOrBlank())Text("رقم الحساب: "+a.number,color=Color.Gray,fontSize=12.sp)
     Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedButton(onClick={favorites=if(a.key in favorites)favorites-a.key else favorites+a.key;scope.launch{try{repo.setFavorite(a.key,a.key in favorites)}catch(e:Exception){error=e.message?:"تعذر حفظ المفضلة"}}},modifier=Modifier.weight(1f)){Icon(if(a.key in favorites)Icons.Default.Star else Icons.Default.StarBorder,null);Text(if(a.key in favorites)"إزالة المفضلة" else "حفظ في المفضلة")}
      Button(onClick={pickReminder(c,a){r->reminders=reminders+r;writeReminders(c,reminders);ReminderReceiver.schedule(c,r)}},modifier=Modifier.weight(1f)){Icon(Icons.Default.Alarm,null);Text("إنشاء تذكير")}}
     }
    }}
   }}
  }
  }
 }
}}
}

@Composable private fun AlertSoundSettings(selectedUri:String?,onChoose:()->Unit,onSilent:()->Unit,onPreview:()->Unit){
 val c=LocalContext.current
 val soundLabel=when{
  selectedUri==""->"صامت — بدون صوت"
  selectedUri==null->"صوت المنبه الافتراضي"
  else->try{RingtoneManager.getRingtone(c,Uri.parse(selectedUri))?.getTitle(c) ?: "نغمة مختارة"}catch(_:Exception){"نغمة مختارة"}
 }
 Column(Modifier.fillMaxWidth().padding(top=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
  Card(colors=CardDefaults.cardColors(containerColor=Color.White),modifier=Modifier.fillMaxWidth()){
   Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
    Icon(Icons.Default.NotificationsActive,null,tint=gold)
    Text("صوت تنبيهات التذكير",fontWeight=FontWeight.Bold,fontSize=18.sp,color=ink)
    Text("الصوت الحالي: $soundLabel",color=Color.Gray)
    Button(onClick=onChoose,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.MusicNote,null);Spacer(Modifier.width(8.dp));Text("اختيار نغمة من الجهاز")}
    OutlinedButton(onClick=onPreview,enabled=selectedUri!="",modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.PlayArrow,null);Spacer(Modifier.width(8.dp));Text("معاينة الصوت")}
    TextButton(onClick=onSilent,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.VolumeOff,null);Spacer(Modifier.width(8.dp));Text("إيقاف صوت التنبيه")}
   }
  }
  Text("يتم تطبيق الصوت المختار على التذكيرات القادمة. يمكنك تغيير الصوت في أي وقت من قائمة النقاط الثلاث أعلى الشاشة.",fontSize=13.sp,color=Color.Gray)
 }
}

private fun readAlertSound(c:android.content.Context):String?=c.getSharedPreferences("altam_settings",0).getString("alert_sound_uri",null)

private fun needsSpecialPermissions(c:android.content.Context):Boolean {
 val alarmMissing=Build.VERSION.SDK_INT>=31 && !(c.getSystemService(android.content.Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
 val overlayMissing=!Settings.canDrawOverlays(c)
 return alarmMissing || overlayMissing
}

@Composable private fun ReminderPanel(items:List<Reminder>,now:Long,onDelete:(Reminder)->Unit,onEdit:(Reminder)->Unit){
 Column{Text("التنبيهات المجدولة",fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=12.dp));if(items.isEmpty())Text("لا توجد تنبيهات مجدولة",color=Color.Gray)
 LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){items(items.sortedBy{it.at},key={it.id}){r->val s=((r.at-now).coerceAtLeast(0)/1000);Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color.White)){Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(r.title,fontWeight=FontWeight.Bold);Text(r.detail,fontSize=12.sp,color=Color.Gray);Text(if(r.at<=now)"حان موعد التنبيه" else remain(s),color=gold,fontWeight=FontWeight.Bold)};IconButton(onClick={onEdit(r)}){Icon(Icons.Default.Edit,"تعديل")};IconButton(onClick={onDelete(r)}){Icon(Icons.Default.Delete,"حذف",tint=red)}}}}}
 }
}
private fun editReminder(c:android.content.Context,r:Reminder,done:(Reminder)->Unit){val cal=Calendar.getInstance().apply{timeInMillis=r.at};DatePickerDialog(c,{_,y,m,d->cal.set(y,m,d);TimePickerDialog(c,{_,h,min->cal.set(Calendar.HOUR_OF_DAY,h);cal.set(Calendar.MINUTE,min);cal.set(Calendar.SECOND,0);done(r.copy(at=cal.timeInMillis))},cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE),false).show()},cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH)).show()}
private fun pickReminder(c:android.content.Context,a:Account,done:(Reminder)->Unit){val cal=Calendar.getInstance().apply{add(Calendar.HOUR,1)};DatePickerDialog(c,{_,y,m,d->cal.set(y,m,d);TimePickerDialog(c,{_,h,min->cal.set(Calendar.HOUR_OF_DAY,h);cal.set(Calendar.MINUTE,min);cal.set(Calendar.SECOND,0);done(Reminder((System.nanoTime() and 0x7fffffff).toInt(),"متابعة: "+a.name,money(a.balance)+" "+a.currency,cal.timeInMillis))},cal.get(Calendar.HOUR_OF_DAY),cal.get(Calendar.MINUTE),false).show()},cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH)).show()}
private fun readReminders(c:android.content.Context):List<Reminder> = try{val a=JSONArray(c.getSharedPreferences("altam_reminders",0).getString("items","[]"));(0 until a.length()).map{val x=a.getJSONObject(it);Reminder(x.getInt("id"),x.getString("title"),x.getString("detail"),x.getLong("at"))}}catch(_:Exception){emptyList()}
private fun writeReminders(c:android.content.Context,rs:List<Reminder>){val a=JSONArray();rs.forEach{a.put(JSONObject().put("id",it.id).put("title",it.title).put("detail",it.detail).put("at",it.at))};c.getSharedPreferences("altam_reminders",0).edit().putString("items",a.toString()).apply()}
private fun money(v:Double?):String = if(v==null) "غير متوفر" else NumberFormat.getNumberInstance(Locale("ar")).apply{minimumFractionDigits=2;maximumFractionDigits=2}.format(kotlin.math.abs(v))
private fun remain(s:Long):String="المتبقي: "+(s/86400)+" يوم "+((s%86400)/3600)+" ساعة "+((s%3600)/60)+" دقيقة "+(s%60)+" ثانية"

private fun showImportNotification(c:android.content.Context,count:Int,date:String?){
 val manager=c.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
 if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(android.app.NotificationChannel("ledger_updates","تحديثات الأرصدة",android.app.NotificationManager.IMPORTANCE_DEFAULT))
 val n=NotificationCompat.Builder(c,"ledger_updates").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("تم تحديث أرصدة العملاء").setContentText("تم تحديث "+count+" حساب بتاريخ "+(date?:"")).setAutoCancel(true).build()
 try{manager.notify(81001,n)}catch(_:SecurityException){}
}

private fun sourceDisplayName(c:android.content.Context,uri:Uri):String = try {
 c.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { cursor ->
  if(cursor.moveToFirst()) cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
 }?.takeIf{it.isNotBlank()} ?: "كشف PDF"
} catch(_:Exception) { "كشف PDF" }
