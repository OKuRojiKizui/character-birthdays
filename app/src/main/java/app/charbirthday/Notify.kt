package app.charbirthday

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private const val DAILY = "app.charbirthday.DAILY"
private const val MIDNIGHT = "app.charbirthday.MIDNIGHT"
private const val HOURLY = "app.charbirthday.HOURLY"
private const val SWITCH = "app.charbirthday.SWITCH"
private const val SNOOZE = "app.charbirthday.SNOOZE"
private const val REMIND = "app.charbirthday.REMIND"
private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

object Alarms {
    fun nextAt(time: LocalTime, now: LocalDateTime): LocalDateTime {
        val t = now.toLocalDate().atTime(time)
        return if (t.isAfter(now)) t else t.plusDays(1)
    }

    fun schedule(c: Context) {
        val now = LocalDateTime.now()
        set(c, nextAt(LocalTime.of(Store.hour, Store.minute), now), Intent(c, AlarmReceiver::class.java).setAction(DAILY))
        set(c, nextAt(LocalTime.of(0, 0, 5), now), Intent(c, AlarmReceiver::class.java).setAction(MIDNIGHT))
    }

    /** While several share the next birthday the widgets take turns; the screen is not woken for that. */
    fun hourly(c: Context, on: Boolean) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(c, 0, Intent(c, AlarmReceiver::class.java).setAction(HOURLY), FLAGS)
        val at = (System.currentTimeMillis() / Widgets.HOUR + 1) * Widgets.HOUR + 1000
        if (!on) am.cancel(pi)
        else if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, pi)
        else am.set(AlarmManager.RTC, at, pi)
    }

    fun set(c: Context, at: LocalDateTime, i: Intent) {
        val am = c.getSystemService(AlarmManager::class.java)
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(c, 0, i, FLAGS)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
    }
}

object Notify {
    private const val CHANNEL = "birthdays"

    fun createChannel(c: Context) = c.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, t(R.string.channel), NotificationManager.IMPORTANCE_HIGH))

    fun allowed(c: Context) = c.getSystemService(NotificationManager::class.java).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Characters to announce on [today], given which lead times are switched on. */
    fun due(list: List<Character>, today: LocalDate, on: (Int) -> Boolean) =
        list.filter { it.known && it.notify && it.daysLeft(today).let { d -> d in listOf(0, 1, 7) && on(d) } }

    fun daily(c: Context) {
        val today = LocalDate.now()
        due(Store.characters, today, Store::offsetOn).forEach { show(c, it, it.next(today)) }
        Store.prefs.edit().putString("notified", today.toString()).apply()
    }

    fun title(ch: Character, date: LocalDate, today: LocalDate): String =
        when (val d = ChronoUnit.DAYS.between(today, date).toInt()) {
            0 -> t(R.string.title_today, ch.name)
            1 -> t(R.string.title_tomorrow, ch.name)
            in 2..400 -> t(R.string.title_days, ch.name, d)
            else -> t(R.string.title_past, ch.name)
        }

    fun show(c: Context, ch: Character, date: LocalDate) {
        if (!allowed(c)) return
        val snooze = Intent(c, AlarmReceiver::class.java).setAction(SNOOZE).setData(Uri.parse("char:${ch.id}")).putExtra("date", date.toString())
        val text = ch.note.ifBlank { Dates.full(date) }
        val b = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(c.getColor(R.color.night))
            .setContentTitle(title(ch, date, LocalDate.now()))
            .setContentText(text)
            .setContentIntent(open(c, ch.id))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, t(R.string.snooze), PendingIntent.getBroadcast(c, 0, snooze, FLAGS))
        val pic = ch.images.firstOrNull()
        val face = Face.of(ch, pic)
        val big = Store.cropped(pic, 800, 400, face, room = 3f)
        if (big != null) b.setLargeIcon(Store.cropped(pic, 192, 192, face, room = 2f))
            .setStyle(NotificationCompat.BigPictureStyle().bigPicture(big).setSummaryText(text))
        else b.setStyle(NotificationCompat.BigTextStyle().bigText(text))
        c.getSystemService(NotificationManager::class.java).notify(ch.id.hashCode(), b.build())
    }

    /** A tap on "+1" in a widget. */
    fun switch(c: Context, widget: Int): PendingIntent =
        PendingIntent.getBroadcast(c, 0, Intent(c, AlarmReceiver::class.java).setAction(SWITCH).setData(Uri.parse("widget:$widget")), FLAGS)

    fun open(c: Context, id: String?): PendingIntent = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java).setData(Uri.parse("char:${id ?: ""}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), FLAGS,
    )
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val ch = Store.byId(i.data?.schemeSpecificPart)
        when (i.action) {
            DAILY -> { Notify.daily(c); Alarms.schedule(c) }
            MIDNIGHT -> { Widgets.updateAll(c); Alarms.schedule(c) }
            HOURLY -> Widgets.updateAll(c)
            SWITCH -> i.data?.schemeSpecificPart?.toIntOrNull()?.let { Widgets.next(c, it) }
            SNOOZE -> if (ch != null) {
                c.getSystemService(NotificationManager::class.java).cancel(ch.id.hashCode())
                Alarms.set(c, LocalDateTime.now().plusHours(1), Intent(i).setAction(REMIND))
            }
            REMIND -> if (ch != null && ch.known) Notify.show(c, ch, LocalDate.parse(i.getStringExtra("date")))
        }
    }
}

class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Lang.refresh()
        Notify.createChannel(c)
        // The phone was off at reminder time, or a journey jumped over it: announce now, once.
        val missed = !LocalTime.now().isBefore(LocalTime.of(Store.hour, Store.minute)) && Store.prefs.getString("notified", "") != LocalDate.now().toString()
        if ((i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_TIMEZONE_CHANGED) && missed) Notify.daily(c)
        Alarms.schedule(c)
        Widgets.updateAll(c)
    }
}
