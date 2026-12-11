package com.tifloacosta.nativeprototype

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

/** User-initiated export, not audio playback. The process owner is the sole
 * conversion executor. Never restart synthesis after the OS kills the process. */
class NativeReaderConversionService : Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var token:String?=null
    private var updates:Job?=null
    private var wakeLock:PowerManager.WakeLock?=null
    private val channel="tiflo-reader-conversion-active"
    private val notificationId=531

    override fun onBind(intent:Intent?):IBinder?=null

    private fun notification(language:String,status:String):Notification{
        val open=PendingIntent.getActivity(this,531,
            Intent(this,NativePrototypeActivity::class.java).putExtra("tifloacosta-open-section","reader"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cancel=PendingIntent.getService(this,532,
            Intent(this,NativeReaderConversionService::class.java).setAction("cancel").putExtra("token",token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,channel)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(conversionCopy(language,0))
            .setContentText(status).setOnlyAlertOnce(true).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null,NativeReaderToolsStrings.get(language,"cancel"),cancel).build())
            .build()
    }

    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        val requested=intent?.getStringExtra("token")
        if(intent?.action=="cancel"){
            if(requested!=null && requested==token)NativeReaderConversionOwner.cancel()
            return START_NOT_STICKY
        }
        if(requested==null || !NativeReaderConversionOwner.acceptsService(requested)){
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if(token==requested)return START_NOT_STICKY
        token=requested
        val language=intent?.getStringExtra("language")?: "es"
        try{
            val manager=getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(channel,conversionCopy(language,0),NotificationManager.IMPORTANCE_LOW))
            val initial=notification(language,NativeReaderToolsStrings.get(language,"generating"))
            if(Build.VERSION.SDK_INT>=35)
                startForeground(notificationId,initial,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
            else if(Build.VERSION.SDK_INT>=29)
                startForeground(notificationId,initial,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(notificationId,initial)
            // Bound CPU wakefulness to a user-initiated active conversion.
            wakeLock=(getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"TifloAcosta:ReaderConversion")
                .apply{setReferenceCounted(false);acquire(6L*60*60*1000)}
            NativeReaderConversionOwner.serviceStarted(requested,true)
            updates?.cancel()
            updates=scope.launch{
                NativeReaderConversionOwner.state.collect{state->
                    if(state.busy)runCatching{manager.notify(notificationId,notification(language,state.status))}
                }
            }
        }catch(_:Exception){
            NativeReaderConversionOwner.serviceStarted(requested,false)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId:Int,fgsType:Int){
        token?.let{NativeReaderConversionOwner.serviceInterrupted(it)}
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy(){
        token?.let{NativeReaderConversionOwner.serviceInterrupted(it)}
        updates?.cancel()
        scope.cancel()
        wakeLock?.let{if(it.isHeld)it.release()}
        wakeLock=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
