package ru.smokingshop.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class ShiftAlarmReceiver:BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent?){
  val pending=goAsync()
  Thread{
   try{
    val id=intent?.getStringExtra("shift_id")?:return@Thread
    if(SupabaseApi.isCheckinMissing(context,id)){
     val alarm=Intent(context,AlarmService::class.java).apply{putExtra("store_name",intent.getStringExtra("store_name")?:"Магазин");putExtra("employee_name",intent.getStringExtra("employee_name")?:"Сотрудник");putExtra("alarm_message","Не подтверждено открытие через 20 минут");putExtra("shift_id",id)}
     ContextCompat.startForegroundService(context,alarm)
    }
   }catch(e:Exception){
    val alarm=Intent(context,AlarmService::class.java).apply{putExtra("store_name",intent?.getStringExtra("store_name")?:"Магазин");putExtra("employee_name",intent?.getStringExtra("employee_name")?:"Сотрудник");putExtra("alarm_message","Не удалось проверить отметку. Проверь интернет!")}
    ContextCompat.startForegroundService(context,alarm)
   }finally{pending.finish()}
  }.start()
 }
}
