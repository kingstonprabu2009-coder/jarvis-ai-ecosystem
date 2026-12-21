package com.kingston.jarvis.control

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.Settings
import android.net.Uri
import android.provider.ContactsContract
import android.provider.CalendarContract
import android.content.pm.PackageManager
import android.Manifest
import java.net.URLEncoder
import java.util.Locale
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.hardware.camera2.CameraManager
import android.app.NotificationManager
import org.json.JSONArray
import org.json.JSONObject

data class DailyCommandResult(val message: String, val stopSession: Boolean = false, val sensitive: Boolean = false)

/** Safe, local-only daily command execution. No UI coordinate automation or permission bypass. */
object DailyVoiceCommandExecutor {
    private const val PREFS = "jarvis_daily_commands_v1"
    private const val NOTES = "notes"
    private const val LOG = "activity"

    fun execute(context: Context, utterance: String, privateMode: Boolean): DailyCommandResult? {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val normalized = utterance.trim().lowercase(Locale.ROOT)
        val candidateJson = if (!privateMode) prefs.getString("contact_candidates", null) else null
        if (candidateJson != null) {
            val choice = when (normalized) { "one", "1", "ஒன்று", "முதல்", "முதலாவது" -> 0; "two", "2", "இரண்டு", "ரெண்டு", "இரண்டாவது" -> 1; "three", "3", "மூன்று", "மூணு", "மூன்றாவது" -> 2; else -> -1 }
            if (choice >= 0) {
                val candidates=readArray(candidateJson); val chosen=candidates.optJSONObject(choice)
                if (chosen != null) {
                    val number=chosen.optString("number"); val name=chosen.optString("name"); val body=prefs.getString("pending_text",null); val kind=prefs.getString("pending_kind","call")
                    prefs.edit().remove("contact_candidates").putString("pending_action",kind).putString("pending_number",number).apply()
                    return DailyCommandResult(if(kind=="call")"${name}-ku call pannattuma? Aama / illa sollunga." else "${name}-ku message: ${body.orEmpty()}. Anuppattuma? Aama / illa sollunga.")
                }
            }
        }
        if (normalized in setOf("aama", "ஆமா", "ஆம்", "yes", "confirm", "சரி", "illa", "இல்லை", "no", "cancel")) {
            val pending = if (privateMode) null else prefs.getString("pending_action", null)
            if (pending != null) {
                if (normalized in setOf("illa", "இல்லை", "no", "cancel")) { prefs.edit().remove("pending_action").remove("pending_number").remove("pending_text").apply(); return DailyCommandResult("சரி, pending action cancel panniten.") }
                val number = prefs.getString("pending_number", null)
                val message = prefs.getString("pending_text", null)
                prefs.edit().remove("pending_action").remove("pending_number").remove("pending_text").apply()
                return when (pending) {
                    "call" -> { if (number.isNullOrBlank()) DailyCommandResult("Contact number கிடைக்கலை; call pannala.") else { app.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); DailyCommandResult("Dial screen open panniten. Call button neenga tap pannunga; call automatic-ah pannala.") } }
                    "whatsapp" -> { if (number.isNullOrBlank() || message.isNullOrBlank()) DailyCommandResult("Recipient/message data கிடைக்கலை; send pannala.") else { val digits=number.filter{it.isDigit()}; val uri=Uri.parse("https://wa.me/$digits?text="+URLEncoder.encode(message,"UTF-8")); app.startActivity(Intent(Intent.ACTION_VIEW,uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); DailyCommandResult("WhatsApp chat open panniten. Message prefill aagum; Send neenga tap pannunga.") } }
                    else -> null
                }
            }
        }
        val command = DailyVoiceCommandParser.parse(utterance) ?: return null
        if (command is DailyVoiceCommand.Stop) return DailyCommandResult("சரி, JARVIS Live session-ஐ நிறுத்துகிறது.", true)
        if (command is DailyVoiceCommand.ConfirmCall) return resolveContact(app, prefs, command.contactQuery, null, privateMode)
        if (command is DailyVoiceCommand.ConfirmMessage) return resolveContact(app, prefs, command.targetQuery, command.message, privateMode)
        if (command is DailyVoiceCommand.QuickAnswer) return DailyCommandResult("இந்த கேள்விக்கு Live Search result வரவில்லை; தவறான answer சொல்ல மாட்டேன். Search-ஐ தனியாக கேளுங்கள்.")
        if (command is DailyVoiceCommand.Remember && privateMode) return DailyCommandResult("Private Mode active; note save pannala.")
        if (command is DailyVoiceCommand.RepeatLast) {
            val previous = prefs.getString("last_reply", null)?.takeIf { it.isNotBlank() }
            return DailyCommandResult(previous ?: "Repeat panna previous JARVIS reply cache-la illa.")
        }

        val result = try {
            when (command) {
                is DailyVoiceCommand.Alarm -> setAlarm(app, command.hour, command.minute, command.label)
                is DailyVoiceCommand.Timer -> {
                    val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, command.minutes * 60 + command.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    app.startActivity(i); "${command.minutes} நிமிட timer-ஐ Clock app-ku அனுப்பினேன்."
                }
                is DailyVoiceCommand.Reminder -> {
                    if (command.hour == null || command.minute == null) "Reminder time தெளிவாக இல்லை; create pannala."
                    else ReminderScheduler.schedule(app, command.text, command.hour, command.minute, command.dayOffset)
                }
                is DailyVoiceCommand.CalendarEvent -> openCalendarEvent(app, command)
                is DailyVoiceCommand.Remember -> saveNote(prefs, command.text)
                is DailyVoiceCommand.ListTodos -> listNotes(prefs)
                is DailyVoiceCommand.ActivitySummary -> if (privateMode) "Private Mode active; activity log save pannala." else activitySummary(prefs)
                is DailyVoiceCommand.Undo -> undo(app, prefs)
                is DailyVoiceCommand.Media -> media(app, command.operation)
                is DailyVoiceCommand.PhoneSetting -> phoneSetting(app, prefs, command.setting, command.enabled)
                is DailyVoiceCommand.ConfirmCall, is DailyVoiceCommand.ConfirmMessage, is DailyVoiceCommand.QuickAnswer, is DailyVoiceCommand.Stop, is DailyVoiceCommand.RepeatLast -> ""
            }
        } catch (_: Exception) { "Android action start ஆகலை; எந்த permission-யும் bypass pannala." }
        if (!privateMode && command !is DailyVoiceCommand.ConfirmCall && command !is DailyVoiceCommand.ConfirmMessage) {
            prefs.edit().putString("last_reply", result).apply()
            appendLog(prefs, safeLabel(command), result)
        }
        return DailyCommandResult(result, sensitive = command is DailyVoiceCommand.ConfirmCall || command is DailyVoiceCommand.ConfirmMessage)
    }

    /** Opens the user's calendar with a prefilled event; the user reviews and taps Save. */
    private fun openCalendarEvent(context: Context, command: DailyVoiceCommand.CalendarEvent): String {
        val zone = java.time.ZoneId.systemDefault()
        val now = java.time.ZonedDateTime.now(zone)
        val start = ReminderTimePolicy.target(now, command.dayOffset, command.hour, command.minute)
        require(start.isAfter(now)) { "Calendar event time must be in the future." }
        val beginMillis = start.toInstant().toEpochMilli()
        val endMillis = start.plusMinutes(command.durationMinutes.toLong()).toInstant().toEpochMilli()
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, command.title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            putExtra(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val day = if (command.dayOffset == 0) "today" else "tomorrow"
        return "Calendar event ready: ${command.title}, $day ${"%02d:%02d".format(command.hour, command.minute)}. Calendar-la review panni Save tap pannunga; naan automatic-ah save pannala."
    }

    private data class ContactMatch(val name: String, val number: String)

    private fun resolveContact(context: Context, prefs: android.content.SharedPreferences, query: String, message: String?, privateMode: Boolean): DailyCommandResult {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return DailyCommandResult("Contacts permission allow pannunga; naan permission grant panna maatten.")
        }
        val matches = findContacts(context, query)
        if (matches.isEmpty()) return DailyCommandResult("இந்த பெயருக்கு matching contact கிடைக்கலை. Contact list-la check pannunga.")
        if (matches.size > 1 && score(matches[0].name, query) - score(matches[1].name, query) < 15) {
            if (!privateMode) prefs.edit().putString("contact_candidates", JSONArray().apply { matches.take(3).forEach { put(JSONObject().put("name",it.name).put("number",it.number)) } }.toString()).putString("pending_text", message).putString("pending_kind", if(message==null)"call" else "whatsapp").apply()
            return DailyCommandResult("எந்த ${query}? ${matches.take(3).mapIndexed{i,c->"${i+1}. ${c.name}"}.joinToString(", ")}. Number sollunga: one, two, or three.")
        }
        val selected=matches.first()
        if (privateMode) return DailyCommandResult("Private Mode active; contact action confirmation save pannala. Private Mode off pannitu retry pannunga.")
        prefs.edit().putString("pending_action", if(message==null)"call" else "whatsapp").putString("pending_number",selected.number).putString("pending_text",message).apply()
        return DailyCommandResult(if(message==null)"${selected.name}-ku call pannattuma? Aama / illa sollunga." else "${selected.name}-ku message: ${message}. Anuppattuma? Aama / illa sollunga.")
    }

    private fun findContacts(context: Context, query: String): List<ContactMatch> {
        val rows=mutableListOf<ContactMatch>()
        val projection=arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER)
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,projection,null,null,null)?.use { c ->
            val ni=c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME); val pi=c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while(c.moveToNext() && rows.size<500){val name=c.getString(ni).orEmpty();val number=c.getString(pi).orEmpty();if(name.isNotBlank()&&number.isNotBlank())rows.add(ContactMatch(name,number))}
        }
        val q=fold(query)
        return rows.distinctBy{it.number}.map{it to score(it.name,q)}.filter{it.second>0}.sortedByDescending{it.second}.take(3).map{it.first}
    }
    private fun fold(value:String)=value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"),"")
    private fun score(name:String, query:String):Int { val n=fold(name);val q=fold(query);if(q.isBlank())return 0;return when{n==q->100;n.startsWith(q)->85;n.contains(q)->70;q.contains(n)->60;else->{val a=n.toSet();val b=q.toSet();val overlap=a.intersect(b).size; if(overlap>=maxOf(2,b.size/2)) overlap*10 else 0}} }

    private fun setAlarm(context: Context, hour: Int, minute: Int, label: String): String {
        val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_MESSAGE, label).putExtra(AlarmClock.EXTRA_SKIP_UI, false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
        return "Alarm request $hour:${"%02d".format(minute)} Clock app-ku anuppinen. Clock screen-la time review panni neenga confirm pannunga; automatic-ah enable pannala."
    }

    private fun saveNote(prefs: android.content.SharedPreferences, text: String): String {
        val safe=text.trim().take(500); if(safe.isBlank()) return "Note text கிடைக்கலை; save pannala."
        val rows=readArray(prefs.getString(NOTES,"[]")); rows.put(JSONObject().put("text",safe).put("created",System.currentTimeMillis())); prefs.edit().putString(NOTES,rows.toString()).putString("undo_kind","note").apply()
        return "சரி, note local-la save panniten."
    }
    private fun listNotes(prefs: android.content.SharedPreferences): String {
        val rows=readArray(prefs.getString(NOTES,"[]")); if(rows.length()==0)return "To-do note எதுவும் save ஆகலை."
        return (0 until rows.length()).mapNotNull{rows.optJSONObject(it)?.optString("text")?.takeIf(String::isNotBlank)}.takeLast(8).joinToString(". ").ifBlank{"To-do list empty."}
    }
    private fun media(context: Context, op: DailyVoiceCommand.Media.Operation): String {
        val audio=context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when(op){
            DailyVoiceCommand.Media.Operation.VOLUME_UP -> {val old=audio.getStreamVolume(AudioManager.STREAM_MUSIC);saveUndo(context,"volume",old);audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,0);return "Volume increase panniten."}
            DailyVoiceCommand.Media.Operation.VOLUME_DOWN -> {val old=audio.getStreamVolume(AudioManager.STREAM_MUSIC);saveUndo(context,"volume",old);audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,0);return "Volume decrease panniten."}
            DailyVoiceCommand.Media.Operation.REPEAT -> return "Music repeat mode-ஐ media app expose pannala; change pannala."
            else -> {
                val keyCode: Int = when(op){
                    DailyVoiceCommand.Media.Operation.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                    DailyVoiceCommand.Media.Operation.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    DailyVoiceCommand.Media.Operation.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
                    else -> return "Media action unavailable."
                }
                val now: Long = SystemClock.uptimeMillis()
                audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
                audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
                return "Media ${op.name.lowercase()} command அனுப்பினேன்; playback verify ஆகலை."
            }
        }
    }
    private fun phoneSetting(context: Context, prefs: android.content.SharedPreferences, setting: DailyVoiceCommand.PhoneSetting.Setting, enabled: Boolean?): String {
        when(setting){
            DailyVoiceCommand.PhoneSetting.Setting.FLASHLIGHT -> {
                if(enabled==null)return "Flashlight on அல்லது off எது வேண்டும் என்று சொல்லுங்கள்."
                val manager=context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id=manager.cameraIdList.firstOrNull{manager.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)==true} ?: return "Flashlight hardware கிடைக்கலை."
                val old=prefs.getInt("torch_state",0)==1;saveUndo(context,"torch",if(old)1 else 0);manager.setTorchMode(id,enabled);prefs.edit().putInt("torch_state",if(enabled)1 else 0).apply();return if(enabled)"Flashlight ON." else "Flashlight OFF."
            }
            DailyVoiceCommand.PhoneSetting.Setting.DO_NOT_DISTURB -> {
                val nm=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if(!nm.isNotificationPolicyAccessGranted){context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return "DND permission settings open panninen; allow pannunga."
                }
                if(enabled==null)return "DND on அல்லது off எது வேண்டும்?"
                saveUndo(context,"dnd",nm.currentInterruptionFilter);nm.setInterruptionFilter(if(enabled)NotificationManager.INTERRUPTION_FILTER_NONE else NotificationManager.INTERRUPTION_FILTER_ALL);return if(enabled)"DND ON." else "DND OFF."
            }
            DailyVoiceCommand.PhoneSetting.Setting.BRIGHTNESS -> {
                if(enabled==null)return "Brightness percentage சொல்லுங்கள்; இல்லையெனில் Android display settings open pannuren."
                if(!Settings.System.canWrite(context)){context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return "Brightness permission settings open panninen; allow pannunga."
                }
                val old=Settings.System.getInt(context.contentResolver,Settings.System.SCREEN_BRIGHTNESS,128);saveUndo(context,"brightness",old);val target=if(enabled)220 else 35;Settings.System.putInt(context.contentResolver,Settings.System.SCREEN_BRIGHTNESS,target);return "Brightness update panniten."
            }
            else -> {val intent=when(setting){DailyVoiceCommand.PhoneSetting.Setting.WIFI->Intent(Settings.Panel.ACTION_WIFI);DailyVoiceCommand.PhoneSetting.Setting.BLUETOOTH->if(Build.VERSION.SDK_INT>=29)Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) else Intent(Settings.ACTION_BLUETOOTH_SETTINGS);DailyVoiceCommand.PhoneSetting.Setting.VOLUME->Intent(Settings.ACTION_SOUND_SETTINGS);else->Intent(Settings.ACTION_SETTINGS)}.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);context.startActivity(intent);return "Android settings panel open panninen; ${setting.name.lowercase()}-ஐ neenga change pannunga."}
        }
    }
    private fun undo(context: Context,prefs:android.content.SharedPreferences):String {
        val kind=prefs.getString("undo_kind",null)?:return "Revert panna recent reversible action illa."
        val value=prefs.getInt("undo_value",-1)
        val message=when(kind){
            "volume"->{(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).setStreamVolume(AudioManager.STREAM_MUSIC,value.coerceAtLeast(0),0);"Previous volume restore panniten."}
            "brightness"->if(Settings.System.canWrite(context)){Settings.System.putInt(context.contentResolver,Settings.System.SCREEN_BRIGHTNESS,value.coerceIn(0,255));"Previous brightness restore panniten."}else "Brightness permission allow pannunga; undo pending."
            "torch"->{val cm=context.getSystemService(Context.CAMERA_SERVICE) as CameraManager;val id=cm.cameraIdList.firstOrNull{cameraId:String->cm.getCameraCharacteristics(cameraId).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)==true};if(id!=null){cm.setTorchMode(id,value==1);prefs.edit().putInt("torch_state",value.coerceIn(0,1)).apply();"Previous flashlight state restore panniten."}else "Flashlight கிடைக்கலை."}
            "dnd"->{val nm=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager;if(nm.isNotificationPolicyAccessGranted){nm.setInterruptionFilter(value);"Previous DND state restore panniten."}else "DND permission allow pannunga; undo pending."}
            "note"->{val rows=readArray(prefs.getString(NOTES,"[]"));if(rows.length()>0)rows.remove(rows.length()-1);prefs.edit().putString(NOTES,rows.toString()).remove("undo_kind").apply();"Last saved note undo panniten."}
            "reminder"->{ val cancelled=ReminderScheduler.cancelLast(context); if(cancelled) "Last JARVIS reminder cancel panniten." else "Cancel panna scheduled JARVIS reminder illa." }
            else->"இந்த action-ஐ automatic-ah revert panna mudiyadhu."
        }
        if(!message.contains("pending"))prefs.edit().remove("undo_kind").apply();return message
    }
    private fun saveUndo(context:Context,kind:String,value:Int)=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString("undo_kind",kind).putInt("undo_value",value).apply()
    private fun safeLabel(c:DailyVoiceCommand)=when(c){is DailyVoiceCommand.Remember->"note_saved";is DailyVoiceCommand.Alarm->"alarm_requested";is DailyVoiceCommand.Timer->"timer_requested";is DailyVoiceCommand.Reminder->"reminder_requested";is DailyVoiceCommand.CalendarEvent->"calendar_event_draft_opened";is DailyVoiceCommand.Media->"media_${c.operation.name.lowercase()}";is DailyVoiceCommand.PhoneSetting->"settings_${c.setting.name.lowercase()}";is DailyVoiceCommand.ConfirmCall->"call_unavailable";is DailyVoiceCommand.ConfirmMessage->"message_unavailable";is DailyVoiceCommand.QuickAnswer->"search_unavailable";is DailyVoiceCommand.ListTodos->"todo_list_read";is DailyVoiceCommand.ActivitySummary->"activity_summary_read";is DailyVoiceCommand.Undo->"undo_requested";is DailyVoiceCommand.RepeatLast->"repeat_last";DailyVoiceCommand.Stop->"stop"}
    private fun appendLog(prefs:android.content.SharedPreferences,action:String,result:String){val rows=readArray(prefs.getString(LOG,"[]"));rows.put(JSONObject().put("at",System.currentTimeMillis()).put("action",action).put("result",result.take(120)));while(rows.length()>80)rows.remove(0);prefs.edit().putString(LOG,rows.toString()).apply()}
    private fun activitySummary(prefs:android.content.SharedPreferences):String{val rows=readArray(prefs.getString(LOG,"[]"));if(rows.length()==0)return "இன்னைக்கு JARVIS activity log empty.";val today=java.time.LocalDate.now();val actions=(0 until rows.length()).mapNotNull{rows.optJSONObject(it)}.filter{runCatching{java.time.Instant.ofEpochMilli(it.optLong("at")).atZone(java.time.ZoneId.systemDefault()).toLocalDate()==today}.getOrDefault(false)};return if(actions.isEmpty())"இன்னைக்கு activity எதுவும் பதிவு ஆகலை." else "இன்னைக்கு ${actions.size} action பதிவு: "+actions.takeLast(6).joinToString(", "){it.optString("action")}}
    private fun readArray(raw:String?)=runCatching{JSONArray(raw?:"[]")}.getOrDefault(JSONArray())
}
