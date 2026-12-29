package ru.smokingshop.alarm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

object SupabaseApi {
    const val BASE_URL = "https://uuqvcgckmqyirxakqsaa.supabase.co"
    const val API_KEY = "sb_publishable_3zPPh9uHAQqWtRKyV9MpSQ_HJuxhsnP"
    private const val PREFS = "alarm_settings"
    data class Shift(val id:String,val store:String,val employee:String,val date:String,val openingWeekday:String,val openingWeekend:String,val timezone:String)

    private fun request(method:String,path:String,body:JSONObject?=null,token:String?=null):String {
        val c=URL(BASE_URL+path).openConnection() as HttpURLConnection
        c.requestMethod=method; c.connectTimeout=15000; c.readTimeout=15000
        c.setRequestProperty("apikey",API_KEY); c.setRequestProperty("Content-Type","application/json")
        if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
        if(body!=null){c.doOutput=true;c.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}}
        val code=c.responseCode; val stream=if(code in 200..299)c.inputStream else c.errorStream
        val response=stream?.bufferedReader()?.use{it.readText()}?:""; c.disconnect()
        if(code !in 200..299)throw IllegalStateException("Сервер ответил $code: $response")
        return response
    }
    fun sendPasswordRecovery(email:String){
        val redirect=URLEncoder.encode("smokingshop://auth/callback","UTF-8")
        request("POST","/auth/v1/recover?redirect_to=$redirect",JSONObject().put("email",email))
    }
    fun updatePassword(accessToken:String,newPassword:String){
        request("PUT","/auth/v1/user",JSONObject().put("password",newPassword),accessToken)
    }
    fun login(context:Context,email:String,password:String){
        val r=JSONObject(request("POST","/auth/v1/token?grant_type=password",JSONObject().put("email",email).put("password",password)))
        context.getSharedPreferences(PREFS,0).edit().putString("access_token",r.getString("access_token")).putString("refresh_token",r.getString("refresh_token")).putLong("token_expires_at",System.currentTimeMillis()+r.optLong("expires_in",3600)*1000L).putString("user_email",email).apply()
    }
    private fun token(context:Context):String{
        val p=context.getSharedPreferences(PREFS,0); val old=p.getString("access_token",null)?:throw IllegalStateException("Сначала войди в аккаунт")
        if(System.currentTimeMillis()<p.getLong("token_expires_at",0L)-60000L)return old
        val refresh=p.getString("refresh_token",null)?:throw IllegalStateException("Нужно войти заново")
        val r=JSONObject(request("POST","/auth/v1/token?grant_type=refresh_token",JSONObject().put("refresh_token",refresh)))
        p.edit().putString("access_token",r.getString("access_token")).putString("refresh_token",r.getString("refresh_token")).putLong("token_expires_at",System.currentTimeMillis()+r.optLong("expires_in",3600)*1000L).apply()
        return r.getString("access_token")
    }
    fun loadShifts(context:Context):List<Shift>{
        val today=LocalDate.now(ZoneId.of("Europe/Moscow")); val end=today.plusDays(14)
        val path="/rest/v1/shift_assignments?select=id,shift_date,stores(name,opening_time_weekday,opening_time_weekend,timezone),employees(full_name),shift_checkins(confirmed_at)&shift_date=gte.$today&shift_date=lte.$end&order=shift_date.asc"
        val rows=JSONArray(request("GET",path,token=token(context))); val out=mutableListOf<Shift>()
        for(i in 0 until rows.length()){val r=rows.getJSONObject(i);val s=r.optJSONObject("stores")?:continue;val e=r.optJSONObject("employees")?:continue
            out.add(Shift(r.getString("id"),s.optString("name","Магазин"),e.optString("full_name","Сотрудник"),r.getString("shift_date"),s.optString("opening_time_weekday","09:00:00"),s.optString("opening_time_weekend","09:00:00"),s.optString("timezone","Europe/Moscow")))}
        return out
    }
    fun isCheckinMissing(context:Context,id:String):Boolean{
        val q=URLEncoder.encode(id,"UTF-8")
        return JSONArray(request("GET","/rest/v1/shift_checkins?select=id&shift_id=eq.$q",token=token(context))).length()==0
    }
    fun alarmTimeMillis(s:Shift):Long{
        val d=LocalDate.parse(s.date);val raw=if(d.dayOfWeek.value>=6)s.openingWeekend else s.openingWeekday
        return ZonedDateTime.of(d,LocalTime.parse(raw.take(8)),ZoneId.of(s.timezone)).plusMinutes(20).toInstant().toEpochMilli()
    }
}
