package com.tifloacosta.nativeprototype

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException

private const val publicPackage="com.tifloacosta.app"
private const val snoozeMs=86400000L
private const val checkIntervalMs=3600000L

internal fun storeUpdateShouldShow(version:Int,snoozedVersion:Int,until:Long,now:Long):Boolean =
    version>0 && (version!=snoozedVersion || until<=now)

private fun updateCopy(language:String,key:Int):String {
    val index=listOf("es","en","fr","de","it","pt").indexOf(language).coerceAtLeast(0)
    return listOf(
        listOf("Hay una actualización de TifloAcosta disponible","A TifloAcosta update is available","Une mise à jour de TifloAcosta est disponible","Ein TifloAcosta-Update ist verfügbar","È disponibile un aggiornamento di TifloAcosta","Está disponível uma atualização do TifloAcosta"),
        listOf("Actualizar","Update","Mettre à jour","Aktualisieren","Aggiorna","Atualizar"),
        listOf("Ahora no","Not now","Pas maintenant","Nicht jetzt","Non ora","Agora não")
    )[key][index]
}

@Composable
internal fun NativeStoreUpdateNotice(language:String) {
    val context=LocalContext.current
    if(context.packageName!=publicPackage)return
    val prefs=remember(context){context.getSharedPreferences("native-store-update-v1",0)}
    var offered by remember{mutableIntStateOf(0)}
    LaunchedEffect(context){
        try {
            val now=System.currentTimeMillis()
            val last=prefs.getLong("last-check",0)
            if(now>=last && now-last<checkIntervalMs)return@LaunchedEffect
            prefs.edit().putLong("last-check",now).apply()
            val info=withTimeoutOrNull(8000){AppUpdateManagerFactory.create(context).appUpdateInfo.await()}
                ?:return@LaunchedEffect
            if(info.updateAvailability()!=UpdateAvailability.UPDATE_AVAILABLE)return@LaunchedEffect
            val version=info.availableVersionCode()
            if(storeUpdateShouldShow(version,prefs.getInt("snoozed-version",0),prefs.getLong("snoozed-until",0),now)){
                offered=version
            }
        } catch(e:CancellationException){throw e}
        catch(_:Exception){/* Offline or unavailable Play service: no interruption. */}
    }
    if(offered>0){
        Text(updateCopy(language,0))
        TextButton(onClick={
            val intent=Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id="+publicPackage)).setPackage("com.android.vending")
            val opened=runCatching{context.startActivity(intent)}.isSuccess ||
                runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id="+publicPackage)))}.isSuccess
            if(opened){
                prefs.edit().putInt("snoozed-version",offered).putLong("snoozed-until",System.currentTimeMillis()+snoozeMs).apply()
                offered=0
            }
        }){Text(updateCopy(language,1))}
        TextButton(onClick={
            prefs.edit().putInt("snoozed-version",offered).putLong("snoozed-until",System.currentTimeMillis()+snoozeMs).apply()
            offered=0
        }){Text(updateCopy(language,2))}
    }
}
