package com.kingston.jarvis.control

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.Settings
import android.net.Uri
import android.os.Build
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
        val command = DailyVoiceCommandParser.parse(utterance) ?: return null
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (command is DailyVoiceCommand.Stop) return DailyCommandResult("சரி, JARVIS Live session-ஐ நிறுத்துகிறது.", true)
        if (command is DailyVoiceCommand.ConfirmCall) return DailyCommandResult("Contact permission மற்றும் verified contact picker flow இங்கே இல்லை. யாரையும் guess பண்ணி call செய்யவில்லை.")
        if (command is DailyVoiceCommand.ConfirmMessage) return DailyCommandResult("WhatsApp contact matching மற்றும் visible Send-button verification இன்னும் இல்லை. Message அனுப்பவில்லை; content அல்லது number log செய்யவில்லை.")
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
                    else setAlarm(app, command.hour, command.minute, command.text.take(120))
                }
                is DailyVoiceCommand.Remember -> saveNote(prefs, command.text)
                is DailyVoiceCommand.ListTodos -> listNotes(prefs)
                is DailyVoiceCommand.ActivitySummary -> if (privateMode) "Private Mode active; activity log save pannala." else activitySummary(prefs)
                is DailyVoiceCommand.Undo -> undo(app, prefs)
                is DailyVoiceCommand.Media -> media(app, command.operation)
                is DailyVoiceCommand.PhoneSetting -> phoneSetting(app, prefs, command.setting, command.enabled)
                is DailyVoiceCommand.ConfirmCall, is DailyVoiceCommand.ConfirmMessage, is DailyVoiceCommand.QuickAnswer, is DailyVoiceCommand.Stop, is DailyVoiceCommand.RepeatLast -> ""
            }
        } catch (_: Exception) { "Android action start ஆகலை; எந்த permission-யும் bypass pannala." }
        if (!privateMode) {
            prefs.edit().putString("last_reply", result).apply()
            appendLog(prefs, safeLabel(command), result)
        }
        return DailyCommandResult(result)
    }

    private fun setAlarm(context: Context, hour: Int, minute: Int, label: String): String {
        val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_MESSAGE, label).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
        return "$hour:$minute reminder/alarm-ஐ Clock app-ku அனுப்பினேன்; Clock screen-la confirm pannunga."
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
            else -> { val key=when(op){DailyVoiceCommand.Media.Operation.NEXT->android.view.KeyEvent.KEYCODE_MEDIA_NEXT;DailyVoiceCommand.Media.Operation.PAUSE->android.view.KeyEvent.KEYCODE_MEDIA_PAUSE;DailyVoiceCommand.Media.Operation.PLAY->android.view.KeyEvent.KEYCODE_MEDIA_PLAY;else->return "Media action unavailable."}; val now=System.currentTimeMillis();audio.dispatchMediaKeyEvent(android.view.KeyEvent(now,now,android.view.KeyEvent.ACTION_DOWN,key));audio.dispatchMediaKeyEvent(android.view.KeyEvent(now,now,android.view.KeyEvent.ACTION_UP,key));return "Media ${op.name.lowercase()} command அனுப்பினேன்; playback verify ஆகலை." }
        }
    }
    private fun phoneSetting(context: Context, prefs: android.content.SharedPreferences, setting: DailyVoiceCommand.PhoneSetting.Setting, enabled: Boolean?): String {
        when(setting){
            DailyVoiceCommand.PhoneSetting.Setting.FLASHLIGHT -> {
                if(enabled==null)return "Flashlight on அல்லது off எது வேண்டும் என்று சொல்லுங்கள்."
                val manager=context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id=manager.cameraIdList.firstOrNull{manager.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)==true} ?: return "Flashlight hardware கிடைக்கலை."
                val old=runCatching{manager.getTorchMode(id)}.getOrDefault(false);saveUndo(context,"torch",if(old)1 else 0);manager.setTorchMode(id,enabled);return if(enabled)"Flashlight ON." else "Flashlight OFF."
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
            "torch"->{val cm=context.getSystemService(Context.CAMERA_SERVICE) as CameraManager;val id=cm.cameraIdList.firstOrNull{cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE)==true};if(id!=null){cm.setTorchMode(id,value==1);"Previous flashlight state restore panniten."}else "Flashlight கிடைக்கலை."}
            "dnd"->{val nm=context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager;if(nm.isNotificationPolicyAccessGranted){nm.setInterruptionFilter(value);"Previous DND state restore panniten."}else "DND permission allow pannunga; undo pending."}
            "note"->{val rows=readArray(prefs.getString(NOTES,"[]"));if(rows.length()>0)rows.remove(rows.length()-1);prefs.edit().putString(NOTES,rows.toString()).remove("undo_kind").apply();"Last saved note undo panniten."}
            "reminder"->"Android Clock alarm already handed off; automatic cancellation available illa."
            else->"இந்த action-ஐ automatic-ah revert panna mudiyadhu."
        }
        if(!message.contains("pending"))prefs.edit().remove("undo_kind").apply();return message
    }
    private fun saveUndo(context:Context,kind:String,value:Int)=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString("undo_kind",kind).putInt("undo_value",value).apply()
    private fun safeLabel(c:DailyVoiceCommand)=when(c){is DailyVoiceCommand.Remember->"note_saved";is DailyVoiceCommand.Alarm->"alarm_requested";is DailyVoiceCommand.Timer->"timer_requested";is DailyVoiceCommand.Reminder->"reminder_requested";is DailyVoiceCommand.Media->"media_${c.operation.name.lowercase()}";is DailyVoiceCommand.PhoneSetting->"settings_${c.setting.name.lowercase()}";is DailyVoiceCommand.ConfirmCall->"call_unavailable";is DailyVoiceCommand.ConfirmMessage->"message_unavailable";is DailyVoiceCommand.QuickAnswer->"search_unavailable";is DailyVoiceCommand.ListTodos->"todo_list_read";is DailyVoiceCommand.ActivitySummary->"activity_summary_read";is DailyVoiceCommand.Undo->"undo_requested";is DailyVoiceCommand.RepeatLast->"repeat_last";DailyVoiceCommand.Stop->"stop"}
    private fun appendLog(prefs:android.content.SharedPreferences,action:String,result:String){val rows=readArray(prefs.getString(LOG,"[]"));rows.put(JSONObject().put("at",System.currentTimeMillis()).put("action",action).put("result",result.take(120)));while(rows.length()>80)rows.remove(0);prefs.edit().putString(LOG,rows.toString()).apply()}
    private fun activitySummary(prefs:android.content.SharedPreferences):String{val rows=readArray(prefs.getString(LOG,"[]"));if(rows.length()==0)return "இன்னைக்கு JARVIS activity log empty.";val today=java.time.LocalDate.now();val actions=(0 until rows.length()).mapNotNull{rows.optJSONObject(it)}.filter{runCatching{java.time.Instant.ofEpochMilli(it.optLong("at")).atZone(java.time.ZoneId.systemDefault()).toLocalDate()==today}.getOrDefault(false)};return if(actions.isEmpty())"இன்னைக்கு activity எதுவும் பதிவு ஆகலை." else "இன்னைக்கு ${actions.size} action பதிவு: "+actions.takeLast(6).joinToString(", "){it.optString("action")}}
    private fun readArray(raw:String?)=runCatching{JSONArray(raw?:"[]")}.getOrDefault(JSONArray())
}
