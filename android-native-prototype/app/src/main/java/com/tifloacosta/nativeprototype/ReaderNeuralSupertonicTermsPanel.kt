package com.tifloacosta.nativeprototype

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal object ReaderNeuralSupertonicTermsCopy {
    private val values=mapOf(
        "es" to listOf("Licencia y condiciones de uso de Supertonic", "Para descargar y utilizar estas voces debes aceptar la licencia OpenRAIL-M completa, incluidas las restricciones de uso de su apartado 5 y anexo A. El audio es generado por inteligencia artificial. Las demás voces y funciones siguen disponibles.", "Leer la licencia", "Acepto la licencia y sus restricciones de uso", "Cancelar", "Licencia aceptada en este dispositivo.", "No se pudo verificar o guardar la licencia. Las voces Supertonic siguen bloqueadas.", "Comprobando la licencia…", "Volver"),
        "en" to listOf("Supertonic license and terms of use", "To download and use these voices you must accept the full OpenRAIL-M license, including the use restrictions in paragraph 5 and Attachment A. Audio is AI-generated. Other voices and features remain available.", "Read the license", "I accept the license and its use restrictions", "Cancel", "License accepted on this device.", "The license could not be verified or saved. Supertonic voices remain blocked.", "Checking the license…", "Back"),
        "pt" to listOf("Licença e condições de utilização do Supertonic", "Para transferir e utilizar estas vozes, é necessário aceitar a licença OpenRAIL-M completa, incluindo as restrições de utilização da secção 5 e do anexo A. O áudio é gerado por inteligência artificial. As restantes vozes e funções continuam disponíveis.", "Ler a licença", "Aceito a licença e as suas restrições de utilização", "Cancelar", "Licença aceite neste dispositivo.", "Não foi possível verificar ou guardar a licença. As vozes Supertonic continuam bloqueadas.", "A verificar a licença…", "Voltar"),
        "fr" to listOf("Licence et conditions d’utilisation de Supertonic", "Pour télécharger et utiliser ces voix, vous devez accepter la licence OpenRAIL-M dans son intégralité, notamment les restrictions d’usage du paragraphe 5 et de l’annexe A. L’audio est généré par intelligence artificielle. Les autres voix et fonctions restent disponibles.", "Lire la licence", "J’accepte la licence et ses restrictions d’usage", "Annuler", "Licence acceptée sur cet appareil.", "Impossible de vérifier ou d’enregistrer la licence. Les voix Supertonic restent bloquées.", "Vérification de la licence…", "Retour"),
        "de" to listOf("Supertonic-Lizenz und Nutzungsbedingungen", "Zum Herunterladen und Verwenden dieser Stimmen müssen Sie die vollständige OpenRAIL-M-Lizenz einschließlich der Nutzungsbeschränkungen in Abschnitt 5 und Anhang A akzeptieren. Audio wird durch KI erzeugt. Andere Stimmen und Funktionen bleiben verfügbar.", "Lizenz lesen", "Ich akzeptiere die Lizenz und ihre Nutzungsbeschränkungen", "Abbrechen", "Lizenz auf diesem Gerät akzeptiert.", "Die Lizenz konnte nicht geprüft oder gespeichert werden. Supertonic-Stimmen bleiben gesperrt.", "Lizenz wird geprüft…", "Zurück"),
        "it" to listOf("Licenza e condizioni d’uso di Supertonic", "Per scaricare e utilizzare queste voci è necessario accettare integralmente la licenza OpenRAIL-M, incluse le restrizioni d’uso del paragrafo 5 e dell’allegato A. L’audio è generato dall’intelligenza artificiale. Le altre voci e funzioni restano disponibili.", "Leggi la licenza", "Accetto la licenza e le sue restrizioni d’uso", "Annulla", "Licenza accettata su questo dispositivo.", "Impossibile verificare o salvare la licenza. Le voci Supertonic rimangono bloccate.", "Verifica della licenza…", "Indietro")
    )
    fun text(index:Int,language:String)=(values[language]?:values.getValue("es"))[index]
}

@Composable
internal fun ReaderNeuralSupertonicTermsPanel(language:String,state:ReaderNeuralSupertonicTermsPolicy.State,
                                             accept:((Boolean)->Unit)->Unit) {
    var open by remember{mutableStateOf(false)}
    var saving by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    fun tr(index:Int)=ReaderNeuralSupertonicTermsCopy.text(index,language)
    val text=state.text
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(state.loading)Text(tr(7),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        else if(text==null)Text(tr(6),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        else {
            Text(tr(if(state.acknowledged)5 else 1))
            OutlinedButton(onClick={failed=false;open=true},modifier=Modifier.fillMaxWidth()){Text(tr(2))}
        }
        if(failed)Text(tr(6),modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    }
    if(open && text!=null){
        val parts=remember(text){text.chunked(1200)}
        AlertDialog(onDismissRequest={if(!saving)open=false},title={Text(tr(0))},text={
            LazyColumn(Modifier.heightIn(max=440.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                item{Text(tr(1))}
                items(parts){part-> Text(part)}
            }
        },confirmButton={TextButton(enabled=!saving,onClick={
            if(state.acknowledged)open=false else {
                saving=true
                accept{ok->saving=false;open=false;failed=!ok}
            }
        }){Text(tr(if(state.acknowledged)8 else 3))}},dismissButton={
            if(!state.acknowledged)TextButton(enabled=!saving,onClick={open=false}){Text(tr(4))}
        })
    }
}
