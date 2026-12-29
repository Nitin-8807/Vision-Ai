package com.nitin.vision

import android.content.*
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock

/** Offline skills: returns a reply, or null to let the AI handle it. */
object VisionSkills {
    fun handle(c: Context, q: String): String? {
        val s = q.lowercase().trim()
        fun go(i: Intent, ok: String) = try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); ok } catch (_: Exception) { "Ye phone par nahi ho paya." }
        Regex("(\\d+) *(minute|min|second|sec)\\w* *(ka )?timer").find(s)?.let {
            val secs = it.groupValues[1].toInt() * if (it.groupValues[2].startsWith("min")) 60 else 1
            return go(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, secs).putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Timer laga raha hoon.")
        }
        Regex("^(?:call|dial) ([+\\d ]{3,})$").find(s)?.let {
            return go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + it.groupValues[1])), "Dialer khol diya.")
        }
        val audio = c.getSystemService(AudioManager::class.java)
        fun volume(d: Int, ok: String): String { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, d, AudioManager.FLAG_SHOW_UI); return ok }
        if (s == "volume up" || s == "volume badhao") return volume(AudioManager.ADJUST_RAISE, "Volume badha diya.")
        if (s == "volume down" || s == "volume kam karo") return volume(AudioManager.ADJUST_LOWER, "Volume kam kar diya.")
        if (s == "battery" || s == "battery kitni hai") return "Battery ${c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} percent hai."
        return null
    }
}
