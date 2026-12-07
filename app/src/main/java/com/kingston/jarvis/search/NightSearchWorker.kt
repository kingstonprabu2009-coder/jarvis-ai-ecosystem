package com.kingston.jarvis.search

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class NightSearchWorker(context:Context,params:WorkerParameters):Worker(context,params){
    override fun doWork():Result {
        if (com.kingston.jarvis.safety.BackgroundResourceGuard.pauseAndQueueSpeech(applicationContext)) return Result.retry()
        val store=SearchStore(applicationContext)
        if(!store.enabled()||store.privateMode())return Result.success()
        val power=applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val connectivity=applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps=connectivity.activeNetwork?.let{connectivity.getNetworkCapabilities(it)}
        val wifi=caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true&&!connectivity.isActiveNetworkMetered
        val hour=ZonedDateTime.now().hour;val night=hour>=22||hour<7
        val thermalHot=Build.VERSION.SDK_INT>=29&&power.currentThermalStatus>=PowerManager.THERMAL_STATUS_MODERATE
        if(!night||power.isInteractive||!wifi||thermalHot){NightSearchScheduler.scheduleNext(applicationContext);return Result.success()}
        return try {
            val items=OpenSearchRepository().collectConfigured(applicationContext,store.nextNightTopics()){
                if (com.kingston.jarvis.safety.BackgroundResourceGuard.pauseAndQueueSpeech(applicationContext)) return@collectConfigured false
                store.enabled()&&!store.privateMode()&&!power.isInteractive&&!(Build.VERSION.SDK_INT>=29&&power.currentThermalStatus>=PowerManager.THERMAL_STATUS_MODERATE)
            }
            store.append(items);store.setNightStatus(if(items.isEmpty())"unavailable" else "ok");if(store.enabled()&&!store.privateMode())NightSearchScheduler.scheduleNext(applicationContext);Result.success()
        }catch(_:Exception){store.setNightStatus("unavailable");if(store.enabled()&&!store.privateMode())NightSearchScheduler.scheduleNext(applicationContext);Result.success()}
    }
}

object NightSearchScheduler {
    private const val UNIQUE="jarvis-night-open-search"
    private fun constraints()=Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).setRequiresBatteryNotLow(true).build()
    fun enable(context:Context){
        val now=ZonedDateTime.now();val hour=now.hour
        val next=if(hour>=22||hour<7)now.plusMinutes(1) else nextNightStart(now)
        enqueue(context,now,next,ExistingWorkPolicy.REPLACE)
    }
    internal fun scheduleNext(context:Context){val now=ZonedDateTime.now();enqueue(context,now,nextNightStart(now),ExistingWorkPolicy.APPEND_OR_REPLACE)}
    private fun nextNightStart(now:ZonedDateTime):ZonedDateTime {
        var next=now.withHour(22).withMinute(0).withSecond(0).withNano(0)
        if(!next.isAfter(now))next=next.plusDays(1)
        return next
    }
    private fun enqueue(context:Context,now:ZonedDateTime,next:ZonedDateTime,policy:ExistingWorkPolicy){
        val delay=java.time.Duration.between(now,next).toMillis().coerceAtLeast(1000L)
        val request=OneTimeWorkRequestBuilder<NightSearchWorker>().setConstraints(constraints()).setInitialDelay(delay,TimeUnit.MILLISECONDS).addTag(UNIQUE).build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE,policy,request)
    }
    fun disable(context:Context){WorkManager.getInstance(context).cancelUniqueWork(UNIQUE)}
}
