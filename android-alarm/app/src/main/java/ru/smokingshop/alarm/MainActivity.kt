package ru.smokingshop.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var emailField: EditText
    private lateinit var passwordField: EditText
    private var stores: List<SupabaseApi.Store> = emptyList()
    private var employees: List<SupabaseApi.Employee> = emptyList()
    private var monthShifts: List<SupabaseApi.Shift> = emptyList()
    private var currentMonth: LocalDate = LocalDate.now(ZoneId.of("Europe/Moscow")).withDayOfMonth(1)
    private var activeSection = "overview"
    private var currentProfile: SupabaseApi.Profile? = null
    private var selectedEmployeeId: String? = null
    private var selectedStoreId: String? = null

    private val gold = Color.rgb(205, 174, 108)
    private val cream = Color.rgb(244, 238, 224)
    private val muted = Color.rgb(166, 157, 139)

    private val soundPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            val u = r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            getSharedPreferences("alarm_settings", 0).edit().putString("ringtone_uri", u?.toString()).apply()
            Toast.makeText(this, "Мелодия сохранена", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = Color.rgb(10, 9, 7)
        window.navigationBarColor = Color.rgb(10, 9, 7)
        requestPermissionsIfNeeded()
        renderLogin()
        val recovery = handleRecoveryLink(intent)
        val prefs = getSharedPreferences("alarm_settings", 0)
        if (!recovery && prefs.getString("access_token", null) != null) {
            openAfterLogin()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        renderLogin()
        handleRecoveryLink(intent)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun prepareRoot() {
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(32))
        }
        scroll.addView(content)
        scroll.setBackground(GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.rgb(24, 21, 17), Color.rgb(7, 7, 7), Color.rgb(10, 10, 9))))
        setContentView(scroll)
    }

    private fun panel(title: String? = null): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = GradientDrawable().apply {
                setColor(Color.rgb(22, 20, 16))
                setStroke(dp(1), Color.rgb(111, 88, 49))
                cornerRadius = dp(22).toFloat()
            }
        }
        val params = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        content.addView(box, params)
        if (!title.isNullOrBlank()) box.addView(label(title, 20f, cream, true))
        return box
    }

    private fun label(value: String, size: Float = 14f, color: Int = cream, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(if (size >= 20f) android.graphics.Typeface.SERIF else android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }

    private fun button(value: String, primary: Boolean = false, action: () -> Unit): Button =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 14.5f
            minHeight = dp(48)
            setTextColor(if (primary) Color.rgb(30, 23, 8) else Color.rgb(245, 220, 151))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                if (primary) setColors(intArrayOf(Color.rgb(232, 202, 139), Color.rgb(181, 139, 65))) else setColor(Color.rgb(34, 31, 25))
                setStroke(dp(1), if (primary) Color.rgb(232, 202, 139) else Color.rgb(105, 86, 54))
            }
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { action() }
        }

    private fun addButtonRow(parent: LinearLayout, items: List<Pair<String, () -> Unit>>) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        parent.addView(row)
        items.forEachIndexed { index, item ->
            val b = button(item.first, index == 0, item.second)
            val lp = LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index > 0) leftMargin = dp(7)
            }
            row.addView(b, lp)
        }
    }

    private fun edit(hintText: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText =
        EditText(this).apply {
            hint = hintText
            inputType = type
            setSingleLine(true)
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(muted)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.rgb(9, 9, 8))
                setStroke(dp(1), Color.rgb(86, 73, 48))
            }
        }

    private fun brandMark(sizeDp: Int = 64): ImageView =
        ImageView(this).apply {
            setImageResource(R.drawable.brand_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
                bottomMargin = dp(8)
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            }
            contentDescription = "Логотип Smoking Shop"
        }

    private fun renderLogin() {
        prepareRoot()
        val box = panel()
        box.addView(brandMark(112))
        box.addView(label("S M O K I N G   S H O P   ·   Я Р О С Л А В Л Ь", 10f, gold, true).apply { gravity = android.view.Gravity.CENTER })
        box.addView(label("Контроль смен", 29f, cream, true).apply { gravity = android.view.Gravity.CENTER; setPadding(0, dp(4), 0, dp(10)) })
        box.addView(label("Вход сотрудника или руководителя", 14f, muted).apply { gravity = android.view.Gravity.CENTER })
        emailField = edit("Рабочая электронная почта", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        emailField.setText(getSharedPreferences("alarm_settings", 0).getString("user_email", ""))
        passwordField = edit("Пароль", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        passwordField.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        box.addView(emailField)
        box.addView(passwordField)
        box.addView(button("Показать пароль") {
            val visible = passwordField.transformationMethod !is HideReturnsTransformationMethod
            passwordField.transformationMethod = if (visible) HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
            passwordField.setSelection(passwordField.text.length)
        })
        box.addView(button("Войти и открыть панель", true) { signIn() })
        box.addView(button("Сбросить / восстановить пароль") { sendRecovery() })
        status = label("Войдите в рабочий аккаунт, чтобы открыть свою смену или панель руководителя.", 13f, muted)
        box.addView(status)
    }

    private fun openAfterLogin() {
        status.text = "Проверяю доступ…"
        Thread {
            try {
                val profile = SupabaseApi.loadMyProfile(this)
                currentProfile = profile
                if (profile.role == "admin" || profile.role == "manager") {
                    runOnUiThread { activeSection = "overview"; renderDashboard(); refreshDashboard() }
                } else {
                    val allowed = SupabaseApi.loadMyStores(this, profile)
                    val today = LocalDate.now(ZoneId.of("Europe/Moscow"))
                    val calendarShifts = SupabaseApi.loadShifts(this, today.toString(), today.plusDays(30).toString(), profile.employeeId)
                    val statsShifts = SupabaseApi.loadShifts(this, today.minusMonths(12).toString(), today.toString(), profile.employeeId)
                    runOnUiThread { renderEmployeeHome(allowed, calendarShifts, statsShifts) }
                }
            } catch (e: Exception) {
                runOnUiThread { renderLogin(); status.text = "Не удалось открыть аккаунт: " + e.message }
            }
        }.start()
    }

    private fun renderEmployeeHome(
        allowed: List<SupabaseApi.Store>,
        calendarShifts: List<SupabaseApi.Shift>,
        statsShifts: List<SupabaseApi.Shift>
    ) {
        prepareRoot()
        val today = LocalDate.now(ZoneId.of("Europe/Moscow"))
        val header = panel()
        header.addView(brandMark(64))
        header.addView(label("SMOKING SHOP", 12f, gold, true))
        header.addView(label("Личный кабинет", 26f, cream, true))
        header.addView(label(currentProfile?.employeeName ?: "", 16f, muted))
        header.addView(button("Выйти из аккаунта") {
            getSharedPreferences("alarm_settings", 0).edit().clear().apply()
            currentProfile = null
            renderLogin()
        })

        val todayPanel = panel("Сегодня")
        val todayShifts = calendarShifts.filter { it.date == today.toString() }
        if (todayShifts.isEmpty()) {
            todayPanel.addView(label("Сегодня у тебя нет назначенной смены.", 15f, cream, true))
            val next = calendarShifts.firstOrNull { it.date > today.toString() }
            if (next != null) {
                val d = LocalDate.parse(next.date).format(DateTimeFormatter.ofPattern("d MMMM", java.util.Locale("ru")))
                todayPanel.addView(label("Ближайшая смена: $d · ${next.store}", 14f, gold))
            } else {
                todayPanel.addView(label("Ближайших назначений пока нет.", 13f, muted))
            }
        } else {
            todayShifts.forEach { shift ->
                val date = LocalDate.parse(shift.date)
                val opening = if (date.dayOfWeek.value >= 6) shift.openingWeekend else shift.openingWeekday
                todayPanel.addView(label(shift.store, 19f, cream, true))
                todayPanel.addView(label("Начало смены · ${opening.take(5)}", 14f, muted))
                val openButton = button("Проверяю статус…", true) {}
                openButton.isEnabled = false
                todayPanel.addView(openButton)
                Thread {
                    try {
                        val opened = SupabaseApi.hasOpenedStoreToday(this, shift.storeId)
                        runOnUiThread {
                            openButton.text = if (opened || shift.confirmedAt != null) "Смена подтверждена ✓" else "Открыть смену"
                            openButton.isEnabled = !(opened || shift.confirmedAt != null)
                            openButton.setOnClickListener {
                                openButton.isEnabled = false
                                openButton.text = "Сохраняю…"
                                Thread {
                                    try {
                                        val profile = currentProfile ?: throw IllegalStateException("Нужно войти заново")
                                        SupabaseApi.openStore(this, shift.storeId, profile)
                                        runOnUiThread {
                                            openButton.text = "Смена открыта ✓"
                                            Toast.makeText(this, "Открытие смены записано.", Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            openButton.text = "Открыть смену"
                                            openButton.isEnabled = true
                                            Toast.makeText(this, "Не удалось открыть смену: " + e.message, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }.start()
                            }
                        }
                    } catch (e: Exception) {
                        runOnUiThread { openButton.text = "Ошибка проверки"; openButton.isEnabled = false }
                    }
                }.start()
            }
        }

        val calendarPanel = panel("Мой календарь смен")
        calendarPanel.addView(label("Твои назначения на ближайшие 30 дней. Чужие смены здесь не отображаются.", 13f, muted))
        val monthGroups = calendarShifts.groupBy { LocalDate.parse(it.date).withDayOfMonth(1) }.toSortedMap()
        if (monthGroups.isEmpty()) {
            calendarPanel.addView(label("На ближайшие 30 дней смен пока нет.", 14f, cream))
        } else {
            monthGroups.forEach { (month, shifts) ->
                addEmployeeMonthCalendar(calendarPanel, month, shifts)
            }
        }
        val schedulePanel = panel("Расписание")
        val upcoming = calendarShifts.sortedBy { it.date }
        if (upcoming.isEmpty()) {
            schedulePanel.addView(label("Когда руководитель назначит тебе смену, она появится здесь.", 14f, muted))
        } else {
            upcoming.forEach { shift ->
                val d = LocalDate.parse(shift.date).format(DateTimeFormatter.ofPattern("EEE, d MMMM", java.util.Locale("ru")))
                val date = LocalDate.parse(shift.date)
                val opening = if (date.dayOfWeek.value >= 6) shift.openingWeekend else shift.openingWeekday
                val statusText = when {
                    shift.manuallyCorrected -> "Исправлено руководителем"
                    shift.confirmedAt != null -> "Подтверждено ✓"
                    else -> "Ожидает открытия"
                }
                val statusColor = if (shift.confirmedAt != null || shift.manuallyCorrected) Color.rgb(134, 207, 154) else gold
                schedulePanel.addView(label("$d · ${shift.store}", 15f, cream, true))
                schedulePanel.addView(label("Начало · ${opening.take(5)}     $statusText", 12f, statusColor))
            }
        }

        val statsPanel = panel("Моя статистика")
        statsPanel.addView(label("За последние 12 месяцев", 13f, muted))
        val past = statsShifts.filter { it.date < today.toString() }
        val corrected = past.count { it.manuallyCorrected }
        val confirmed = past.filter { it.confirmedAt != null || it.manuallyCorrected }
        val onTime = confirmed.count { shift ->
            if (shift.manuallyCorrected) false
            else try { java.time.Instant.parse(shift.confirmedAt).toEpochMilli() <= SupabaseApi.alarmTimeMillis(shift) } catch (_: Exception) { false }
        }
        val late = confirmed.count { shift ->
            if (shift.manuallyCorrected) false
            else try { java.time.Instant.parse(shift.confirmedAt).toEpochMilli() > SupabaseApi.alarmTimeMillis(shift) } catch (_: Exception) { false }
        }
        val missed = past.count { it.confirmedAt == null && !it.manuallyCorrected }
        statsPanel.addView(label("Всего смен · ${past.size}", 16f, cream, true))
        statsPanel.addView(label("Открыто в пределах 20 минут · $onTime", 14f, Color.rgb(134, 207, 154)))
        statsPanel.addView(label("Открыто позже · $late", 14f, gold))
        statsPanel.addView(label("Пропущено без отметки · $missed", 14f, Color.rgb(220, 125, 110)))
        statsPanel.addView(label("Исправлено руководителем · $corrected", 14f, muted))
        statsPanel.addView(label("Будущих смен · ${calendarShifts.count { it.date >= today.toString() }}", 14f, cream))
        val infoPanel = panel("Полезная информация")
        infoPanel.addView(label("Если не получается открыть смену, проверь интернет и сразу сообщи руководителю. Не нажимай кнопку повторно, если видишь, что магазин уже открыт.", 13f, muted))
        infoPanel.addView(label("Вопросы по расписанию и заменам решает руководитель.", 13f, muted))
    }

    private fun addEmployeeMonthCalendar(parent: LinearLayout, month: LocalDate, shifts: List<SupabaseApi.Shift>) {
        parent.addView(label(month.format(DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale("ru"))).replaceFirstChar { it.uppercase() }, 16f, gold, true))
        val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        weekdays.forEach { name ->
            head.addView(label(name, 10f, muted, true).apply { gravity = android.view.Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        parent.addView(head)
        val offset = month.dayOfWeek.value - 1
        val days = month.lengthOfMonth()
        val byDate = shifts.groupBy { LocalDate.parse(it.date).dayOfMonth }
        var n = 1
        while (n <= days) {
            val week = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (col in 0..6) {
                val dateNum = n - offset
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    setPadding(dp(2), dp(4), dp(2), dp(4))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(Color.rgb(15, 14, 11))
                        setStroke(dp(1), Color.rgb(69, 54, 27))
                    }
                }
                if (dateNum in 1..days) {
                    cell.addView(label(dateNum.toString(), 12f, cream, true))
                    if (!byDate[dateNum].isNullOrEmpty()) cell.addView(label("●", 8f, Color.rgb(134, 207, 154), true))
                } else cell.addView(label(" ", 12f, muted))
                week.addView(cell, LinearLayout.LayoutParams(0, dp(43), 1f).apply { rightMargin = dp(2); bottomMargin = dp(2) })
                n++
            }
            parent.addView(week)
        }
        parent.addView(label("● — назначена смена. Подробности смотри в расписании ниже.", 11f, muted))
    }

    private fun renderDashboard() {
        prepareRoot()
        val header = panel()
        header.addView(brandMark(54))
        header.addView(label("SMOKING SHOP", 12f, gold, true))
        header.addView(label("Панель руководителя", 24f, cream, true))
        header.addView(label(getSharedPreferences("alarm_settings", 0).getString("user_email", "") ?: "", 12f, muted))
        header.addView(button("Выйти из аккаунта") {
            getSharedPreferences("alarm_settings", 0).edit().clear().apply()
            renderLogin()
            status.text = "Вы вышли из аккаунта."
        })
        status = label("Подключаюсь к общей базе…", 13f, muted)
        content.addView(status)
        val nav = panel()
        nav.addView(label("РАЗДЕЛЫ", 11f, gold, true))
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nav.addView(row1); nav.addView(row2)
        listOf("overview" to "Обзор", "calendar" to "Календарь", "employees" to "Сотрудники", "stores" to "Магазины", "alarm" to "Тревога").forEachIndexed { i, pair ->
            val target = if (i < 2) row1 else row2
            val b = button(pair.second, activeSection == pair.first) { activeSection = pair.first; renderDashboard() }
            val lp = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6); bottomMargin = dp(6) }
            target.addView(b, lp)
        }
        renderMyStoreOpeningSection()
        renderSection()
    }

    private fun renderMyStoreOpeningSection() {
        val profile=currentProfile ?: return
        val box=panel("Моя смена сегодня")
        box.addView(label("Если сегодня ты фактически открываешь магазин, отметь это здесь. Отметка будет записана на твоё имя.",13f,muted))
        box.addView(label("Загружаю доступные магазины…",13f,muted))
        Thread {
            try {
                val allowed=SupabaseApi.loadMyStores(this,profile)
                runOnUiThread {
                    box.removeAllViews()
                    box.addView(label("Моя смена сегодня",20f,cream,true))
                    box.addView(label("Если сегодня ты фактически открываешь магазин, отметь это здесь. Отметка будет записана на твоё имя.",13f,muted))
                    if(allowed.isEmpty()) box.addView(label("Тебе пока не назначен магазин. Проверь привязку у руководителя.",13f,gold))
                    allowed.forEach { store ->
                        val b=button("Проверяю статус…",true) {}
                        b.isEnabled=false
                        box.addView(label(store.name,16f,cream,true))
                        box.addView(b)
                        Thread {
                            try {
                                val opened=SupabaseApi.hasOpenedStoreToday(this,store.id)
                                runOnUiThread {
                                    b.text=if(opened) "Смена уже открыта" else "Открыть смену"
                                    b.isEnabled=!opened
                                    b.setOnClickListener {
                                        b.isEnabled=false;b.text="Сохраняю…"
                                        Thread {
                                            try {
                                                SupabaseApi.openStore(this,store.id,profile)
                                                runOnUiThread { b.text="Смена открыта ✓";Toast.makeText(this,"Открытие магазина записано на твоё имя.",Toast.LENGTH_LONG).show() }
                                            } catch(e:Exception) {
                                                runOnUiThread { b.text="Открыть смену";b.isEnabled=true;Toast.makeText(this,"Не удалось подтвердить открытие: "+e.message,Toast.LENGTH_LONG).show() }
                                            }
                                        }.start()
                                    }
                                }
                            } catch(e:Exception) {
                                runOnUiThread { b.text="Не удалось проверить статус";b.isEnabled=false }
                            }
                        }.start()
                    }
                }
            } catch(e:Exception) {
                runOnUiThread { box.addView(label("Не удалось загрузить магазины: "+e.message,13f,Color.RED)) }
            }
        }.start()
    }

    private fun renderSection() {
        when (activeSection) {
            "calendar" -> renderCalendarSection()
            "employees" -> renderEmployeesSection()
            "stores" -> renderStoresSection()
            "employeeDetail" -> renderEmployeeDetailSection()
            "storeDetail" -> renderStoreDetailSection()
            "alarm" -> renderAlarmSection()
            else -> renderOverviewSection()
        }
    }

    private fun refreshDashboard() {
        status.text = "Обновляю магазины, сотрудников и расписание…"
        Thread {
            try {
                val newStores = SupabaseApi.loadStores(this)
                val newEmployees = SupabaseApi.loadEmployees(this)
                val start = currentMonth.toString()
                val end = currentMonth.plusMonths(1).minusDays(1).toString()
                val newMonthShifts = SupabaseApi.loadShifts(this, start, end)
                val upcoming = SupabaseApi.loadShifts(this)
                scheduleShiftAlarms(upcoming)
                stores = newStores
                employees = newEmployees
                monthShifts = newMonthShifts
                runOnUiThread {
                    renderDashboard()
                    status.text = "Данные синхронизированы с сайтом."
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Не удалось обновить данные: ${e.message}" }
            }
        }.start()
    }

    private fun scheduleShiftAlarms(shifts: List<SupabaseApi.Shift>) {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (Build.VERSION.SDK_INT >= 31 && !alarmManager.canScheduleExactAlarms()) return
        val now = System.currentTimeMillis()
        shifts.forEach { shift ->
            val intent = Intent(this, ShiftAlarmReceiver::class.java).apply {
                putExtra("shift_id", shift.id)
                putExtra("store_name", shift.store)
                putExtra("employee_name", shift.employee)
            }
            val operation = PendingIntent.getBroadcast(
                this, shift.id.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, maxOf(SupabaseApi.alarmTimeMillis(shift), now + 5000L), operation
            )
        }
    }

    private fun renderOverviewSection() {
        val p = panel("Состояние системы")
        val today = LocalDate.now(ZoneId.of("Europe/Moscow")).toString()
        val todays = monthShifts.filter { it.date == today }
        val late = monthShifts.count { it.confirmedAt == null && System.currentTimeMillis() > SupabaseApi.alarmTimeMillis(it) }
        p.addView(label("Магазинов: ${stores.size}    Сотрудников: ${employees.count { it.isActive }}", 15f, gold, true))
        p.addView(label("Смен в этом месяце: ${monthShifts.size}", 14f, cream))
        p.addView(label("На сегодня: ${todays.size}    Просроченных отметок: $late", 14f, if (late > 0) Color.rgb(232, 139, 117) else muted))
        p.addView(button("↻ Обновить данные", true) { refreshDashboard() })
        val list = panel("Ближайшие смены")
        val upcoming = monthShifts.filter { it.date >= today }.sortedBy { it.date }.take(8)
        if (upcoming.isEmpty()) list.addView(label("В этом месяце будущих смен нет.", 14f, muted))
        upcoming.forEach { list.addView(shiftSummary(it)) }
    }

    private fun shiftSummary(shift: SupabaseApi.Shift): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(label("${shift.date.split("-").reversed().joinToString(".")} · ${shift.store}", 15f, cream, true))
        row.addView(label("${shift.employee} · открытие ${openingTime(shift)}", 13f, muted))
        row.addView(label(shiftStatus(shift), 12f, if (shift.confirmedAt != null) Color.rgb(134, 207, 154) else if (System.currentTimeMillis() > SupabaseApi.alarmTimeMillis(shift)) Color.rgb(232, 139, 117) else gold))
        return row
    }

    private fun openingTime(shift: SupabaseApi.Shift): String {
        val d = LocalDate.parse(shift.date)
        return (if (d.dayOfWeek.value >= 6) shift.openingWeekend else shift.openingWeekday).take(5)
    }

    private fun shiftStatus(shift: SupabaseApi.Shift): String = when {
        shift.confirmedAt != null -> "✓ Подтверждено"
        System.currentTimeMillis() > SupabaseApi.alarmTimeMillis(shift) -> "Не подтверждено вовремя"
        else -> "Ожидается подтверждение"
    }

    private fun renderCalendarSection() {
        val p = panel("Календарь смен")
        p.addView(label("Все магазины и назначения на месяц", 13f, muted))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(button("‹") {
            currentMonth = currentMonth.minusMonths(1)
            refreshDashboard()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(label(currentMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale("ru"))), 17f, gold, true).apply {
            gravity = android.view.Gravity.CENTER
        }, LinearLayout.LayoutParams(0, -2, 2f))
        controls.addView(button("›") {
            currentMonth = currentMonth.plusMonths(1)
            refreshDashboard()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        p.addView(controls)
        p.addView(button("＋ Добавить смену", true) { showAddShiftDialog() })
        val byDate = monthShifts.sortedWith(compareBy<SupabaseApi.Shift> { it.date }.thenBy { it.store })
            .groupBy { it.date }
        if (byDate.isEmpty()) p.addView(label("На этот месяц пока нет назначенных смен.", 14f, muted))
        byDate.forEach { (date, shifts) ->
            p.addView(label(date.split("-").reversed().joinToString("."), 17f, gold, true))
            shifts.forEach { shift ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), dp(9), dp(10), dp(9))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(9).toFloat()
                        setColor(Color.rgb(15, 14, 11))
                        setStroke(dp(1), Color.rgb(69, 54, 27))
                    }
                }
                card.addView(label(shift.store, 15f, cream, true))
                card.addView(label("${shift.employee} · открытие ${openingTime(shift)}", 13f, muted))
                card.addView(label(shiftStatus(shift), 12f, if (shift.confirmedAt != null) Color.rgb(134, 207, 154) else if (System.currentTimeMillis() > SupabaseApi.alarmTimeMillis(shift)) Color.rgb(232, 139, 117) else gold))
                val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                actions.addView(button("Замена") { showReplaceDialog(shift) }, LinearLayout.LayoutParams(0, -2, 1f))
                actions.addView(button("Удалить") { confirmDeleteShift(shift) }, LinearLayout.LayoutParams(0, -2, 1f))
                card.addView(actions)
                p.addView(card)
                val space = label("", 3f); p.addView(space)
            }
        }
    }

    private fun showAddShiftDialog() {
        if (stores.isEmpty() || employees.none { it.isActive }) {
            Toast.makeText(this, "Сначала добавь магазин и активного сотрудника.", Toast.LENGTH_LONG).show()
            return
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val storeSpinner = Spinner(this)
        storeSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, stores.map { it.name })
        val activeEmployees = employees.filter { it.isActive }
        val employeeSpinner = Spinner(this)
        employeeSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, activeEmployees.map { it.fullName + if (it.isSubstitute) " · подмена" else "" })
        var chosenDate = LocalDate.now(ZoneId.of("Europe/Moscow"))
        lateinit var dateButton: Button
        dateButton = button("Дата: ${chosenDate.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}") {
            DatePickerDialog(this, { _, y, m, d ->
                chosenDate = LocalDate.of(y, m + 1, d)
                dateButtonText(dateButton, chosenDate)
            }, chosenDate.year, chosenDate.monthValue - 1, chosenDate.dayOfMonth).show()
        }
        val notes = edit("Примечание (необязательно)")
        box.addView(label("Магазин", 12f, muted)); box.addView(storeSpinner)
        box.addView(label("Сотрудник", 12f, muted)); box.addView(employeeSpinner)
        box.addView(dateButton); box.addView(notes)
        AlertDialog.Builder(this).setTitle("Новое назначение").setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Назначить") { _, _ ->
                runTask("Сохраняю смену…", {
                    SupabaseApi.createShift(this, stores[storeSpinner.selectedItemPosition].id, activeEmployees[employeeSpinner.selectedItemPosition].id, chosenDate.toString(), notes.text.toString().trim().ifBlank { null })
                })
            }.show()
    }

    private fun dateButtonText(button: Button, date: LocalDate) {
        button.text = "Дата: ${date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
    }

    private fun showReplaceDialog(shift: SupabaseApi.Shift) {
        val active = employees.filter { it.isActive }
        if (active.isEmpty()) return
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, active.map { it.fullName + if (it.isSubstitute) " · подмена" else "" })
        val current = active.indexOfFirst { it.id == shift.employeeId }
        if (current >= 0) spinner.setSelection(current)
        AlertDialog.Builder(this).setTitle("Замена · ${shift.store}").setMessage("Выбери нового сотрудника")
            .setView(spinner).setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                runTask("Сохраняю замену…", { SupabaseApi.replaceShiftEmployee(this, shift.id, active[spinner.selectedItemPosition].id) })
            }.show()
    }

    private fun confirmDeleteShift(shift: SupabaseApi.Shift) {
        AlertDialog.Builder(this).setTitle("Удалить смену?")
            .setMessage("${shift.store} · ${shift.date} · ${shift.employee}")
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Удалить") { _, _ -> runTask("Удаляю назначение…", { SupabaseApi.deleteShift(this, shift.id) }) }
            .show()
    }

    private fun renderEmployeesSection() {
        val p = panel("Сотрудники")
        p.addView(label("Основной состав и подменные сотрудники", 13f, muted))
        p.addView(button("＋ Добавить сотрудника", true) { showAddEmployeeDialog() })
        if (employees.isEmpty()) p.addView(label("Список сотрудников пока пуст.", 14f, muted))
        employees.forEach { employee ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(9), dp(10), dp(9))
                background = GradientDrawable().apply {
                    cornerRadius = dp(9).toFloat()
                    setColor(Color.rgb(15, 14, 11))
                    setStroke(dp(1), Color.rgb(69, 54, 27))
                }
            }
            card.addView(label(employee.fullName, 16f, cream, true))
            card.addView(button("Открыть карточку сотрудника", true) { selectedEmployeeId = employee.id; activeSection = "employeeDetail"; renderDashboard() })
            card.addView(label(employee.email, 12f, muted))
            card.addView(label(employee.phone ?: "Телефон не указан", 12f, muted))
            card.addView(label(if (employee.isSubstitute) "Подменный сотрудник" else "Основной состав", 12f, gold))
            card.addView(button(if (employee.isActive) "Отключить сотрудника" else "Включить сотрудника", !employee.isActive) {
                runTask("Обновляю сотрудника…", { SupabaseApi.setEmployeeActive(this, employee.id, !employee.isActive) })
            })
            p.addView(card)
        }
    }

    private fun showAddEmployeeDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = edit("Имя и фамилия")
        val email = edit("Рабочая почта", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val phone = edit("Телефон", InputType.TYPE_CLASS_PHONE)
        val substitute = CheckBox(this).apply { text = "Подменный сотрудник"; setTextColor(cream) }
        box.addView(name); box.addView(email); box.addView(phone); box.addView(substitute)
        AlertDialog.Builder(this).setTitle("Новый сотрудник").setView(box)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Добавить") { _, _ ->
                if (name.text.isBlank() || email.text.isBlank()) {
                    Toast.makeText(this, "Укажи имя и рабочую почту.", Toast.LENGTH_LONG).show()
                } else {
                    runTask("Добавляю сотрудника…", { SupabaseApi.addEmployee(this, name.text.toString().trim(), email.text.toString().trim(), phone.text.toString().trim().ifBlank { null }, substitute.isChecked) })
                }
            }.show()
    }

    private fun renderStoresSection() {
        val p = panel("Магазины")
        p.addView(label("Часовой пояс всех точек — Москва (UTC+3)", 13f, muted))
        stores.forEach { store ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = dp(9).toFloat()
                    setColor(Color.rgb(15, 14, 11))
                    setStroke(dp(1), Color.rgb(69, 54, 27))
                }
            }
            card.addView(label(store.name, 16f, cream, true))
            card.addView(button("Открыть магазин", true) { selectedStoreId = store.id; activeSection = "storeDetail"; renderDashboard() })
            card.addView(label("Будни · ${store.openingWeekday.take(5)}", 14f, gold))
            card.addView(label("Выходные · ${store.openingWeekend.take(5)}", 14f, muted))
            p.addView(card)
        }
    }


    private fun renderEmployeeDetailSection() {
        val employee = employees.firstOrNull { it.id == selectedEmployeeId }
        if (employee == null) { panel("Сотрудник не найден"); return }
        val shifts = monthShifts.filter { it.employeeId == employee.id }.sortedBy { it.date }
        val confirmed = shifts.count { it.confirmedAt != null }
        val p = panel("Карточка сотрудника")
        p.addView(label(employee.fullName, 22f, cream, true))
        p.addView(label(employee.email, 13f, muted))
        p.addView(label(employee.phone ?: "Телефон не указан", 13f, muted))
        p.addView(label(if (employee.isSubstitute) "Подменный сотрудник" else "Основной состав", 13f, gold))
        p.addView(label("За выбранный месяц: ${shifts.size} смен · $confirmed подтверждено · ${shifts.size - confirmed} без отметки", 14f, cream, true))
        p.addView(button("← К списку сотрудников") { activeSection = "employees"; renderDashboard() })
        renderDetailCalendar("Календарь смен сотрудника", shifts, true)
    }

    private fun renderStoreDetailSection() {
        val store = stores.firstOrNull { it.id == selectedStoreId }
        if (store == null) { panel("Магазин не найден"); return }
        val shifts = monthShifts.filter { it.storeId == store.id }.sortedBy { it.date }
        val confirmed = shifts.count { it.confirmedAt != null }
        val p = panel("Карточка магазина")
        p.addView(label(store.name, 22f, cream, true))
        p.addView(label("График работы", 15f, gold, true))
        p.addView(label("Понедельник–пятница · ${store.openingWeekday.take(5)}", 14f, cream))
        p.addView(label("Суббота–воскресенье · ${store.openingWeekend.take(5)}", 14f, cream))
        p.addView(label("Часовой пояс · Москва (UTC+3)", 12f, muted))
        p.addView(label("За выбранный месяц: ${shifts.size} смен · $confirmed подтверждено · ${shifts.size - confirmed} без отметки", 14f, cream, true))
        p.addView(button("← К списку магазинов") { activeSection = "stores"; renderDashboard() })

        val staffPanel = panel("Закреплённые сотрудники и допуск")
        staffPanel.addView(label("Загружаю список сотрудников…", 13f, muted))
        Thread {
            try {
                val linked = SupabaseApi.loadStoreEmployees(this, store.id)
                runOnUiThread {
                    staffPanel.removeAllViews()
                    staffPanel.addView(label("Закреплённые сотрудники", 16f, gold, true))
                    val regular = linked.filter { !it.isSubstitute }
                    val substitutes = linked.filter { it.isSubstitute }
                    if (regular.isEmpty()) staffPanel.addView(label("Основные сотрудники пока не закреплены.", 13f, muted))
                    regular.forEach { employee ->
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
                        row.addView(label(employee.fullName, 14f, cream, true), LinearLayout.LayoutParams(0, -2, 1f))
                        row.addView(button("Убрать", false) { runTask("Убираю сотрудника из магазина…", { SupabaseApi.unlinkEmployeeFromStore(this, employee.id, store.id) }) })
                        staffPanel.addView(row)
                    }
                    staffPanel.addView(label("Подменные сотрудники с доступом", 16f, gold, true))
                    if (substitutes.isEmpty()) staffPanel.addView(label("Подменные пока не допущены к этому магазину.", 13f, muted))
                    substitutes.forEach { employee ->
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
                        row.addView(label(employee.fullName, 14f, cream, true), LinearLayout.LayoutParams(0, -2, 1f))
                        row.addView(button("Отозвать", false) { runTask("Отзываю доступ подменного…", { SupabaseApi.unlinkEmployeeFromStore(this, employee.id, store.id) }) })
                        staffPanel.addView(row)
                    }
                    val activeChoices = employees.filter { it.isActive && linked.none { link -> link.id == it.id } }
                    if (activeChoices.isNotEmpty()) {
                        staffPanel.addView(label("Добавить сотрудника или подменного", 15f, gold, true))
                        val spinner = Spinner(this)
                        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, activeChoices.map { it.fullName + if (it.isSubstitute) " · подмена" else "" })
                        staffPanel.addView(spinner)
                        staffPanel.addView(button("Разрешить открывать этот магазин", true) {
                            val chosen = activeChoices.getOrNull(spinner.selectedItemPosition) ?: return@button
                            runTask("Сохраняю доступ к магазину…", { SupabaseApi.linkEmployeeToStore(this, chosen.id, store.id) })
                        })
                    } else {
                        staffPanel.addView(label("Все активные сотрудники уже привязаны к этому магазину.", 12f, muted))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { staffPanel.removeAllViews(); staffPanel.addView(label("Не удалось загрузить доступы: ${e.message}", 13f, Color.RED)) }
            }
        }.start()
        val historyPanel = panel("Последние открытия магазина")
        historyPanel.addView(label("Загружаю историю…", 13f, muted))
        Thread {
            try {
                val openings = SupabaseApi.loadStoreOpenings(this, store.id)
                runOnUiThread {
                    historyPanel.removeAllViews()
                    if (openings.isEmpty()) historyPanel.addView(label("Открытий пока нет.", 13f, muted))
                    openings.forEach { opening ->
                        val date = try { LocalDate.parse(opening.workDate).format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) } catch (_: Exception) { opening.workDate }
                        val time = try { java.time.Instant.parse(opening.confirmedAt).atZone(ZoneId.of("Europe/Moscow")).format(DateTimeFormatter.ofPattern("HH:mm")) } catch (_: Exception) { "—" }
                        val row = panel()
                        row.addView(label("$date · $time", 15f, gold, true))
                        row.addView(label("Фактически открыл: ${employees.firstOrNull { it.id == opening.actualEmployeeId }?.fullName ?: "Сотрудник"}", 13f, cream))
                        val activeEmployees = employees.filter { it.isActive }
                        if (activeEmployees.isNotEmpty()) {
                            val picker = Spinner(this)
                            picker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, activeEmployees.map { it.fullName + if (it.isSubstitute) " · подмена" else "" })
                            val current = activeEmployees.indexOfFirst { it.id == opening.actualEmployeeId }
                            if (current >= 0) picker.setSelection(current)
                            row.addView(label("Исправить фактического сотрудника", 12f, muted))
                            row.addView(picker)
                            row.addView(button("Сохранить сотрудника", true) {
                                val chosen = activeEmployees.getOrNull(picker.selectedItemPosition) ?: return@button
                                if (chosen.id == opening.actualEmployeeId) {
                                    Toast.makeText(this, "Этот сотрудник уже указан.", Toast.LENGTH_SHORT).show()
                                } else {
                                    AlertDialog.Builder(this).setTitle("Исправить открытие?")
                                        .setMessage("Указать ${chosen.fullName} как фактически открывшего магазин? Если на эту дату есть смена, сотрудник и отметка смены тоже обновятся.")
                                        .setNegativeButton("Отмена", null)
                                        .setPositiveButton("Сохранить") { _, _ ->
                                            runTask("Исправляю запись об открытии…", { SupabaseApi.updateStoreOpening(this, store.id, opening.workDate, chosen.id) })
                                        }.show()
                                }
                            })
                        }
                        row.addView(button("Удалить ошибочное открытие", false) {
                            AlertDialog.Builder(this).setTitle("Удалить открытие?")
                                .setMessage("Удалить запись за $date? Если к этой дате привязана смена, её отметка о подтверждении тоже будет сброшена. Магазин можно будет открыть повторно.")
                                .setNegativeButton("Отмена", null)
                                .setPositiveButton("Удалить") { _, _ ->
                                    runTask("Удаляю ошибочное открытие…", { SupabaseApi.deleteStoreOpening(this, store.id, opening.workDate) })
                                }.show()
                        })
                        historyPanel.addView(row)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { historyPanel.removeAllViews(); historyPanel.addView(label("Не удалось загрузить историю: ${e.message}", 13f, Color.RED)) }
            }
        }.start()
        renderDetailCalendar("Календарь смен магазина", shifts, false)
    }

    private fun renderDetailCalendar(title: String, shifts: List<SupabaseApi.Shift>, employeeMode: Boolean) {
        val p = panel(title)
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(button("‹") { currentMonth = currentMonth.minusMonths(1); refreshDashboard() }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(label(currentMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", java.util.Locale("ru"))), 16f, gold, true).apply { gravity = android.view.Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 3f))
        controls.addView(button("›") { currentMonth = currentMonth.plusMonths(1); refreshDashboard() }, LinearLayout.LayoutParams(0, -2, 1f))
        p.addView(controls)
        val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        weekdays.forEach { day -> header.addView(label(day, 11f, gold, true).apply { gravity = android.view.Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 1f)) }
        p.addView(header)
        val first = currentMonth
        val offset = first.dayOfWeek.value - 1
        val days = first.lengthOfMonth()
        val byDate = shifts.groupBy { it.date }
        var day = 1
        while (day <= days) {
            val week = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (col in 0..6) {
                val dateNum = day - offset
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(4), dp(5), dp(4), dp(5))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(7).toFloat()
                        setColor(Color.rgb(15, 14, 11))
                        setStroke(dp(1), Color.rgb(69, 54, 27))
                    }
                }
                if (dateNum in 1..days) {
                    val date = first.withDayOfMonth(dateNum).toString()
                    val dayShifts = byDate[date].orEmpty()
                    cell.addView(label(dateNum.toString(), 12f, gold, true))
                    dayShifts.take(2).forEach { shift ->
                        cell.addView(label(if (employeeMode) shift.store else shift.employee, 9f, cream, true))
                        cell.addView(label(if (shift.confirmedAt != null) "✓" else "·", 10f, if (shift.confirmedAt != null) Color.rgb(134,207,154) else muted))
                    }
                    if (dayShifts.size > 2) cell.addView(label("+${dayShifts.size - 2}", 9f, muted))
                } else cell.addView(label(" ", 12f, muted))
                week.addView(cell, LinearLayout.LayoutParams(0, dp(72), 1f).apply { rightMargin = dp(2); bottomMargin = dp(3) })
                day++
            }
            p.addView(week)
        }
        p.addView(label("Зелёная отметка ✓ — смена подтверждена. В календаре сотрудника показан магазин, в календаре магазина — сотрудник.", 11f, muted))
        if (shifts.isEmpty()) p.addView(label("На этот месяц смен не назначено.", 13f, muted))
    }

    private fun renderAlarmSection() {
        val p = panel("Громкая тревога")
        p.addView(label("Контроль открытия срабатывает через 20 минут после времени открытия магазина.", 13f, muted))
        p.addView(button("Выбрать мелодию тревоги") { chooseRingtone() })
        p.addView(button("Тест тревоги через 10 секунд", true) { scheduleTest() })
        p.addView(button("Остановить тревогу") { stopService(Intent(this, AlarmService::class.java)) })
    }

    private fun runTask(message: String, action: () -> Unit) {
        status.text = message
        Thread {
            try {
                action()
                val newStores = SupabaseApi.loadStores(this)
                val newEmployees = SupabaseApi.loadEmployees(this)
                val start = currentMonth.toString()
                val end = currentMonth.plusMonths(1).minusDays(1).toString()
                val newShifts = SupabaseApi.loadShifts(this, start, end)
                scheduleShiftAlarms(SupabaseApi.loadShifts(this))
                stores = newStores; employees = newEmployees; monthShifts = newShifts
                runOnUiThread { renderDashboard(); status.text = "Изменения сохранены и синхронизированы." }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Не удалось выполнить действие: ${e.message}" }
            }
        }.start()
    }

    private fun signIn() {
        val e = emailField.text.toString().trim()
        val pw = passwordField.text.toString()
        if (e.isBlank() || pw.isBlank()) {
            Toast.makeText(this, "Введи почту и пароль", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "Подключаюсь к серверу…"
        Thread {
            try {
                SupabaseApi.login(this, e, pw)
                openAfterLogin()
            } catch (x: Exception) {
                runOnUiThread { status.text = "Не удалось войти: ${x.message}" }
            }
        }.start()
    }

    private fun sendRecovery() {
        val e = emailField.text.toString().trim()
        if (e.isBlank()) {
            Toast.makeText(this, "Сначала укажи рабочую почту", Toast.LENGTH_LONG).show()
            return
        }
        status.text = "Отправляю письмо для восстановления…"
        Thread {
            try {
                SupabaseApi.sendPasswordRecovery(e)
                runOnUiThread { status.text = "Письмо отправлено. Открой ссылку в письме на этом телефоне." }
            } catch (x: Exception) {
                runOnUiThread { status.text = "Не удалось отправить письмо: ${x.message}" }
            }
        }.start()
    }

    private fun handleRecoveryLink(i: Intent?): Boolean {
        val data = i?.data ?: return false
        if (data.scheme != "smokingshop" || data.host != "auth") return false
        val values = (data.fragment ?: "").split("&").mapNotNull { part ->
            val p = part.split("=", limit = 2)
            if (p.size == 2) p[0] to Uri.decode(p[1]) else null
        }.toMap()
        val access = values["access_token"]
        if (values["type"] != "recovery" || access.isNullOrBlank()) {
            status.text = "Ссылка восстановления неполная или устарела. Запроси новое письмо."
            return true
        }
        val field = edit("Новый пароль", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        AlertDialog.Builder(this).setTitle("Новый пароль").setMessage("Придумай новый пароль для администратора.").setView(field)
            .setNegativeButton("Отмена", null).setPositiveButton("Сохранить") { _, _ ->
                val pw = field.text.toString()
                if (pw.length < 6) {
                    status.text = "Пароль должен содержать не менее 6 символов."
                    return@setPositiveButton
                }
                status.text = "Сохраняю новый пароль…"
                Thread {
                    try {
                        SupabaseApi.updatePassword(access, pw)
                        runOnUiThread {
                            status.text = "Пароль успешно изменён. Теперь войди с новым паролем."
                            passwordField.setText("")
                            getSharedPreferences("alarm_settings", 0).edit().clear().apply()
                        }
                    } catch (x: Exception) {
                        runOnUiThread { status.text = "Не удалось изменить пароль: ${x.message}" }
                    }
                }.start()
            }.show()
        i.data = null
        return true
    }

    private fun chooseRingtone() {
        val u = getSharedPreferences("alarm_settings", 0).getString("ringtone_uri", null)?.let(Uri::parse)
        soundPicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Мелодия тревоги")
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, u)
        })
    }

    private fun requestPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
        if (Build.VERSION.SDK_INT >= 31) {
            val a = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!a.canScheduleExactAlarms()) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
    }

    private fun scheduleTest() {
        val a = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val i = PendingIntent.getBroadcast(this, 100, Intent(this, AlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 10000L, i)
        Toast.makeText(this, "Тест назначен на 10 секунд", Toast.LENGTH_SHORT).show()
    }
}