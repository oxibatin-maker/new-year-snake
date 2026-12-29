package ru.smokingshop.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private lateinit var status:TextView
    private lateinit var email:EditText
    private lateinit var password:EditText
    private lateinit var loginButton:Button
    private val soundPicker=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
        if(r.resultCode==RESULT_OK){val u=r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);getSharedPreferences("alarm_settings",0).edit().putString("ringtone_uri",u?.toString()).apply();Toast.makeText(this,"Мелодия сохранена",0).show()}
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val l=LinearLayout(this).apply{orientation=1;setPadding(40,48,40,40)}
        l.addView(TextView(this).apply{text="Smoking Shop\nКонтроль открытия";textSize=25f})
        status=TextView(this).apply{text="Войди в аккаунт администратора, чтобы загрузить смены.";textSize=16f;setPadding(0,20,0,20)};l.addView(status)
        email=EditText(this).apply{hint="Почта администратора";inputType=InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;setSingleLine(true)}
        password=EditText(this).apply{hint="Пароль";inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD;setSingleLine(true);importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO}
        l.addView(email);l.addView(password)
        l.addView(Button(this).apply{text="Показать пароль";setOnClickListener{
            val visible=password.transformationMethod !is HideReturnsTransformationMethod
            password.transformationMethod=if(visible)HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
            text=if(visible)"Скрыть пароль" else "Показать пароль"
            password.setSelection(password.text.length)
        }})
        val p=getSharedPreferences("alarm_settings",0);email.setText(p.getString("user_email",""))
        loginButton=Button(this).apply{text="Войти и подключить контроль";setOnClickListener{signIn()}}
        l.addView(loginButton)
        l.addView(Button(this).apply{text="Сбросить / восстановить пароль";setOnClickListener{sendRecovery()}})
        l.addView(Button(this).apply{text="Обновить расписание";setOnClickListener{loadSchedule()}})
        l.addView(Button(this).apply{text="Выбрать мелодию тревоги";setOnClickListener{chooseRingtone()}})
        l.addView(Button(this).apply{text="Тест тревоги через 10 секунд";setOnClickListener{scheduleTest()}})
        l.addView(Button(this).apply{text="Остановить тревогу";setOnClickListener{stopService(Intent(this@MainActivity,AlarmService::class.java))}})
        l.addView(TextView(this).apply{text="\nКонтрольное время — через 20 минут после открытия. Разреши приложению работать без ограничений батареи Samsung.";textSize=14f})
        setContentView(l);requestPermissionsIfNeeded()
        handleRecoveryLink(intent)
        if(p.getString("access_token",null)!=null)status.text="Аккаунт сохранён: ${p.getString("user_email","")}. Нажми «Обновить расписание»."
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);handleRecoveryLink(intent)}
    private fun sendRecovery(){
        val e=email.text.toString().trim()
        if(e.isBlank()){Toast.makeText(this,"Сначала укажи почту администратора",Toast.LENGTH_LONG).show();return}
        status.text="Отправляю письмо для восстановления…"
        Thread{try{SupabaseApi.sendPasswordRecovery(e);runOnUiThread{status.text="Письмо отправлено. Открой ссылку в письме на этом телефоне."}}catch(x:Exception){runOnUiThread{status.text="Не удалось отправить письмо: ${x.message}"}}}.start()
    }
    private fun handleRecoveryLink(i:Intent?){
        val data=i?.data?:return
        if(data.scheme!="smokingshop"||data.host!="auth")return
        val values=(data.fragment?:"").split("&").mapNotNull{part->val p=part.split("=",limit=2);if(p.size==2)p[0] to Uri.decode(p[1]) else null}.toMap()
        val access=values["access_token"]
        if(values["type"]!="recovery"||access.isNullOrBlank()){status.text="Ссылка восстановления неполная или устарела. Запроси новое письмо.";return}
        val field=EditText(this).apply{hint="Новый пароль";inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD}
        AlertDialog.Builder(this).setTitle("Новый пароль").setMessage("Придумай новый пароль для администратора.").setView(field)
            .setNegativeButton("Отмена",null).setPositiveButton("Сохранить"){_,_->val pw=field.text.toString()
                if(pw.length<6){status.text="Пароль должен содержать не менее 6 символов.";return@setPositiveButton}
                status.text="Сохраняю новый пароль…"
                Thread{try{SupabaseApi.updatePassword(access,pw);runOnUiThread{status.text="Пароль успешно изменён. Теперь войди с новым паролем.";password.setText("");getSharedPreferences("alarm_settings",0).edit().clear().apply()}}catch(x:Exception){runOnUiThread{status.text="Не удалось изменить пароль: ${x.message}"}}}.start()
            }.show()
        i.data=null
    }
    private fun signIn(){
        val e=email.text.toString().trim();val pw=password.text.toString()
        if(e.isBlank()||pw.isBlank()){Toast.makeText(this,"Введи почту и пароль",1).show();return}
        loginButton.isEnabled=false
        status.text="Подключаюсь к серверу…"
        Thread{try{SupabaseApi.login(this,e,pw);runOnUiThread{loginButton.isEnabled=true;password.text.clear();loadSchedule()}}catch(x:Exception){runOnUiThread{loginButton.isEnabled=true;status.text="Не удалось войти: ${x.message}"}}}.start()
    }
    private fun loadSchedule(){
        status.text="Загружаю расписание…"
        Thread{try{
            val shifts=SupabaseApi.loadShifts(this);val now=System.currentTimeMillis();var count=0
            for(s in shifts){val t=SupabaseApi.alarmTimeMillis(s)
                val i=Intent(this,ShiftAlarmReceiver::class.java).apply{putExtra("shift_id",s.id);putExtra("store_name",s.store);putExtra("employee_name",s.employee)}
                val pi=PendingIntent.getBroadcast(this,s.id.hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val am=getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if(Build.VERSION.SDK_INT>=31&&!am.canScheduleExactAlarms())throw IllegalStateException("Разреши точные будильники")
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,maxOf(t,now+5000L),pi);count++
            }
            val next=shifts.minByOrNull{SupabaseApi.alarmTimeMillis(it)}
            val detail=next?.let{val d=Instant.ofEpochMilli(SupabaseApi.alarmTimeMillis(it)).atZone(ZoneId.of("Europe/Moscow")).format(DateTimeFormatter.ofPattern("dd.MM HH:mm")); "\nБлижайшая: ${it.store}, ${it.employee} — $d"}?:"\nБудущих смен в базе нет."
            runOnUiThread{status.text="Подключено. Назначено тревог: $count.$detail";if(count==0)Toast.makeText(this,"Сначала назначь будущие смены на сайте.",1).show()}
        }catch(x:Exception){runOnUiThread{status.text="Ошибка загрузки: ${x.message}"}}}.start()
    }
    private fun chooseRingtone(){
        val u=getSharedPreferences("alarm_settings",0).getString("ringtone_uri",null)?.let(Uri::parse)
        soundPicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply{putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE,RingtoneManager.TYPE_ALARM);putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE,"Мелодия тревоги");putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT,true);putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT,false);putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,u)})
    }
    private fun requestPermissionsIfNeeded(){
        if(Build.VERSION.SDK_INT>=33)ActivityCompat.requestPermissions(this,arrayOf(Manifest.permission.POST_NOTIFICATIONS),10)
        if(Build.VERSION.SDK_INT>=31){val a=getSystemService(Context.ALARM_SERVICE) as AlarmManager;if(!a.canScheduleExactAlarms())startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))}
    }
    private fun scheduleTest(){val a=getSystemService(Context.ALARM_SERVICE) as AlarmManager;val i=PendingIntent.getBroadcast(this,100,Intent(this,AlarmReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE);a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,System.currentTimeMillis()+10000L,i);Toast.makeText(this,"Тест назначен на 10 секунд",1).show()}
}
