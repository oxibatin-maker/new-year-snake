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

    data class Shift(
        val id:String, val store:String, val employee:String, val date:String,
        val openingWeekday:String, val openingWeekend:String, val timezone:String,
        val storeId:String="", val employeeId:String="", val notes:String?=null,
        val confirmedAt:String?=null, val manuallyCorrected:Boolean=false
    )
    data class Store(
        val id:String, val name:String, val openingWeekday:String,
        val openingWeekend:String, val timezone:String
    )
    data class Profile(val role:String,val employeeId:String,val employeeName:String,val isSubstitute:Boolean)
    data class StoreOpening(val workDate:String,val actualEmployeeId:String,val confirmedAt:String)
    data class Employee(
        val id:String, val fullName:String, val email:String,
        val phone:String?, val isSubstitute:Boolean, val isActive:Boolean
    )

    private fun request(method:String,path:String,body:JSONObject?=null,token:String?=null,prefer:String?=null):String {
        val c=URL(BASE_URL+path).openConnection() as HttpURLConnection
        c.requestMethod=method; c.connectTimeout=15000; c.readTimeout=15000
        c.setRequestProperty("apikey",API_KEY); c.setRequestProperty("Content-Type","application/json")
        if(token!=null)c.setRequestProperty("Authorization","Bearer $token")
        if(prefer!=null)c.setRequestProperty("Prefer",prefer)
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
    fun loadStores(context:Context):List<Store>{
        val rows=JSONArray(request("GET","/rest/v1/stores?select=id,name,opening_time_weekday,opening_time_weekend,timezone,is_active&is_active=eq.true&order=name.asc",token=token(context)))
        val out=mutableListOf<Store>()
        for(i in 0 until rows.length()){val r=rows.getJSONObject(i);out.add(Store(r.getString("id"),r.optString("name","Магазин"),r.optString("opening_time_weekday","09:00:00"),r.optString("opening_time_weekend","09:00:00"),r.optString("timezone","Europe/Moscow")))}
        return out
    }
    fun loadEmployees(context:Context):List<Employee>{
        val rows=JSONArray(request("GET","/rest/v1/employees?select=id,full_name,email,phone,is_substitute,is_active&order=full_name.asc",token=token(context)))
        val out=mutableListOf<Employee>()
        for(i in 0 until rows.length()){val r=rows.getJSONObject(i);out.add(Employee(r.getString("id"),r.optString("full_name","Сотрудник"),r.optString("email",""),r.optString("phone",null),r.optBoolean("is_substitute",false),r.optBoolean("is_active",true)))}
        return out
    }
    fun loadShifts(context:Context,fromDate:String?=null,toDate:String?=null,employeeId:String?=null):List<Shift>{
        val today=LocalDate.now(ZoneId.of("Europe/Moscow"))
        val from=fromDate?:today.toString();val to=toDate?:today.plusDays(14).toString()
        val employeeFilter = if (employeeId.isNullOrBlank()) "" else "&employee_id=eq.$employeeId"
        val path="/rest/v1/shift_assignments?select=id,store_id,employee_id,shift_date,notes,stores(name,opening_time_weekday,opening_time_weekend,timezone),employees(full_name),shift_checkins(confirmed_at)&shift_date=gte.$from&shift_date=lte.$to$employeeFilter&order=shift_date.asc"
        val rows=JSONArray(request("GET",path,token=token(context))); val out=mutableListOf<Shift>()
        val shiftIds = (0 until rows.length()).map { rows.getJSONObject(it).getString("id") }
        val correctedIds = mutableSetOf<String>()
        if (shiftIds.isNotEmpty()) {
            try {
                val inList = shiftIds.joinToString(",")
                val overrides = JSONArray(request("GET","/rest/v1/shift_status_overrides?select=shift_id,status&shift_id=in.($inList)&status=eq.on_time",token=token(context)))
                for (i in 0 until overrides.length()) correctedIds.add(overrides.getJSONObject(i).getString("shift_id"))
            } catch (_: Exception) {
                // Employee access to manager-only correction records may be restricted.
                // Keep the employee schedule available even when overrides cannot be read.
            }
        }
        for(i in 0 until rows.length()){
            val r=rows.getJSONObject(i);val s=r.optJSONObject("stores")?:continue;val e=r.optJSONObject("employees")?:continue
            val checkins=r.optJSONArray("shift_checkins")
            val confirmed=if(checkins!=null&&checkins.length()>0)checkins.optJSONObject(0)?.optString("confirmed_at")?.takeIf{!it.isNullOrBlank()} else null
            val id=r.getString("id")
            out.add(Shift(id,s.optString("name","Магазин"),e.optString("full_name","Сотрудник"),r.getString("shift_date"),s.optString("opening_time_weekday","09:00:00"),s.optString("opening_time_weekend","09:00:00"),s.optString("timezone","Europe/Moscow"),r.optString("store_id",""),r.optString("employee_id",""),r.optString("notes",null),confirmed,correctedIds.contains(id)))
        }
        return out
    }
    fun isCheckinMissing(context:Context,id:String):Boolean{
        val q=URLEncoder.encode(id,"UTF-8")
        val t=token(context)
        val checked=JSONArray(request("GET","/rest/v1/shift_checkins?select=id&shift_id=eq.$q",token=t)).length()>0
        if(checked)return false
        val ack=JSONArray(request("GET","/rest/v1/shift_alert_acknowledgements?select=shift_id&shift_id=eq.$q",token=t)).length()>0
        return !ack
    }
    fun acknowledgeAlert(context:Context,shiftId:String,profile:Profile){
        val body=JSONObject().put("shift_id",shiftId).put("acknowledged_by",profile.employeeId)
        request("POST","/rest/v1/shift_alert_acknowledgements",body,token=token(context))
    }
    fun createShift(context:Context,storeId:String,employeeId:String,date:String,notes:String?){
        val body=JSONObject().put("store_id",storeId).put("employee_id",employeeId).put("shift_date",date)
        if(!notes.isNullOrBlank())body.put("notes",notes)
        request("POST","/rest/v1/shift_assignments",body,token(context))
    }
    fun replaceShiftEmployee(context:Context,shiftId:String,employeeId:String){
        request("PATCH","/rest/v1/shift_assignments?id=eq.$shiftId",JSONObject().put("employee_id",employeeId),token(context))
    }
    fun deleteShift(context:Context,shiftId:String){
        request("DELETE","/rest/v1/shift_assignments?id=eq.$shiftId",token=token(context))
    }
    fun addEmployee(context:Context,fullName:String,email:String,phone:String?,isSubstitute:Boolean){
        val body=JSONObject().put("full_name",fullName).put("email",email).put("is_substitute",isSubstitute)
        if(!phone.isNullOrBlank())body.put("phone",phone)
        request("POST","/rest/v1/employees",body,token(context))
    }
    fun setEmployeeActive(context:Context,id:String,active:Boolean){
        request("PATCH","/rest/v1/employees?id=eq.$id",JSONObject().put("is_active",active),token(context))
    }
    fun loadMyProfile(context:Context):Profile{
        val t=token(context)
        val auth=JSONObject(request("GET","/auth/v1/user",token=t))
        val uid=auth.getString("id")
        val rows=JSONArray(request("GET","/rest/v1/profiles?select=role,employee_id&user_id=eq.$uid",token=t))
        if(rows.length()==0)throw IllegalStateException("Для аккаунта не найдена карточка сотрудника")
        val p=rows.getJSONObject(0);val role=p.optString("role","employee");val employeeId=p.optString("employee_id","")
        if(employeeId.isBlank())throw IllegalStateException("Аккаунт не привязан к сотруднику")
        val er=JSONArray(request("GET","/rest/v1/employees?select=full_name,is_substitute,is_active&id=eq.$employeeId",token=t))
        if(er.length()==0||!er.getJSONObject(0).optBoolean("is_active",false))throw IllegalStateException("Карточка сотрудника отключена или не найдена")
        val e=er.getJSONObject(0)
        return Profile(role,employeeId,e.optString("full_name","Сотрудник"),e.optBoolean("is_substitute",false))
    }
    fun loadMyStores(context:Context,profile:Profile):List<Store>{
        if(profile.role=="admin" || profile.role=="manager")return loadStores(context)
        val rows=JSONArray(request("GET","/rest/v1/employee_stores?select=store_id&employee_id=eq.${profile.employeeId}",token=token(context)))
        val ids=mutableSetOf<String>();for(i in 0 until rows.length())ids.add(rows.getJSONObject(i).getString("store_id"))
        return loadStores(context).filter{ids.contains(it.id)}
    }
    fun loadStoreEmployees(context:Context,storeId:String):List<Employee>{
        val rows=JSONArray(request("GET","/rest/v1/employee_stores?select=employee_id,employees(id,full_name,email,phone,is_substitute,is_active)&store_id=eq.$storeId",token=token(context)))
        val out=mutableListOf<Employee>()
        for(i in 0 until rows.length()){
            val row=rows.getJSONObject(i)
            val e=row.optJSONObject("employees")?:continue
            out.add(Employee(e.optString("id",row.optString("employee_id")),e.optString("full_name","Сотрудник"),e.optString("email",""),e.optString("phone",null),e.optBoolean("is_substitute",false),e.optBoolean("is_active",true)))
        }
        return out
    }
    fun linkEmployeeToStore(context:Context,employeeId:String,storeId:String){
        request("POST","/rest/v1/employee_stores",JSONObject().put("employee_id",employeeId).put("store_id",storeId),token=token(context))
    }
    fun unlinkEmployeeFromStore(context:Context,employeeId:String,storeId:String){
        request("DELETE","/rest/v1/employee_stores?employee_id=eq.$employeeId&store_id=eq.$storeId",token=token(context))
    }
    fun loadStoreOpenings(context:Context,storeId:String):List<StoreOpening>{
        val rows=JSONArray(request("GET","/rest/v1/store_openings?select=work_date,actual_employee_id,confirmed_at&store_id=eq.$storeId&order=work_date.desc&limit=10",token=token(context)))
        val out=mutableListOf<StoreOpening>()
        for(i in 0 until rows.length()){
            val r=rows.getJSONObject(i)
            out.add(StoreOpening(r.optString("work_date",""),r.optString("actual_employee_id",""),r.optString("confirmed_at","")))
        }
        return out
    }
    fun updateStoreOpening(context:Context,storeId:String,workDate:String,employeeId:String){
        val t=token(context)
        request("PATCH","/rest/v1/store_openings?store_id=eq.$storeId&work_date=eq.$workDate",JSONObject().put("actual_employee_id",employeeId),token=t)
        val shifts=JSONArray(request("GET","/rest/v1/shift_assignments?select=id&store_id=eq.$storeId&shift_date=eq.$workDate",token=t))
        if(shifts.length()>0){
            val shiftId=shifts.getJSONObject(0).getString("id")
            request("PATCH","/rest/v1/shift_assignments?id=eq.$shiftId",JSONObject().put("employee_id",employeeId),token=t)
            request("POST","/rest/v1/shift_checkins?on_conflict=shift_id",JSONObject().put("shift_id",shiftId).put("confirmed_at",java.time.Instant.now().toString()),token=t,prefer="resolution=merge-duplicates,return=minimal")
        }
    }
    fun deleteStoreOpening(context:Context,storeId:String,workDate:String){
        val t=token(context)
        val shifts=JSONArray(request("GET","/rest/v1/shift_assignments?select=id&store_id=eq.$storeId&shift_date=eq.$workDate",token=t))
        for(i in 0 until shifts.length()){
            val shiftId=shifts.getJSONObject(i).getString("id")
            request("DELETE","/rest/v1/shift_checkins?shift_id=eq.$shiftId",token=t)
        }
        request("DELETE","/rest/v1/store_openings?store_id=eq.$storeId&work_date=eq.$workDate",token=t)
    }
    fun hasOpenedStoreToday(context:Context,storeId:String):Boolean{
        val day=LocalDate.now(ZoneId.of("Europe/Moscow")).toString()
        val rows=JSONArray(request("GET","/rest/v1/store_openings?select=id&store_id=eq.$storeId&work_date=eq.$day",token=token(context)))
        return rows.length()>0
    }
    fun openStore(context:Context,storeId:String,profile:Profile){
        val day=LocalDate.now(ZoneId.of("Europe/Moscow")).toString()
        val t=token(context)
        val body=JSONObject().put("store_id",storeId).put("work_date",day).put("actual_employee_id",profile.employeeId)
        request("POST","/rest/v1/store_openings",body,token=t)
        val shifts=JSONArray(request("GET","/rest/v1/shift_assignments?select=id&store_id=eq.$storeId&employee_id=eq.${profile.employeeId}&shift_date=eq.$day",token=t))
        if(shifts.length()>0){
            val shiftId=shifts.getJSONObject(0).getString("id")
            request("POST","/rest/v1/shift_checkins",JSONObject().put("shift_id",shiftId),token=t)
        }
    }
    fun alarmTimeMillis(s:Shift):Long{
        val d=LocalDate.parse(s.date);val raw=if(d.dayOfWeek.value>=6)s.openingWeekend else s.openingWeekday
        return ZonedDateTime.of(d,LocalTime.parse(raw.take(8)),ZoneId.of(s.timezone)).plusMinutes(20).toInstant().toEpochMilli()
    }
}