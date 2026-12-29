package com.tifloacosta.nativeprototype

import java.nio.ByteBuffer

/** Portable, versioned, allowlisted snapshot of general Android UI preferences.
 * Not a reader/library archive, account export or device backup. */
internal data class NativeAppSettingsSnapshot(
    val language: String,
    val theme: String,
    val textSize: Int,
    val lineSpacing: Int,
    val strongText: Boolean,
    val adjustableMenus: Boolean
) {
    companion object {
        const val FILE_NAME = "TifloAcosta-ajustes-android.txt"
        const val MAX_BYTES = 4096
        private const val HEADER = "TifloAcosta.Android.Settings/1"
        val languages = setOf("", "es", "en", "fr", "de", "it", "pt")
        val themes = setOf("system", "light", "dark", "contrast-light", "contrast-dark")
        private val keys = setOf("language", "theme", "textSize", "lineSpacing", "strongText", "adjustableMenus")

        fun decode(bytes: ByteArray): NativeAppSettingsSnapshot {
            require(bytes.isNotEmpty() && bytes.size <= MAX_BYTES)
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            val lines = text.replace("\r\n", "\n").removeSuffix("\n").split('\n')
            require(lines.size == keys.size + 1 && lines.first() == HEADER)
            val values = mutableMapOf<String, String>()
            for (line in lines.drop(1)) {
                val separator = line.indexOf('=')
                require(separator > 0)
                val key = line.substring(0, separator)
                require(key in keys && key !in values)
                values[key] = line.substring(separator + 1)
            }
            require(values.keys == keys)
            fun int(key: String) = values.getValue(key).let { raw ->
                require(raw.length == 1 && raw[0] in '0'..'9')
                raw.toInt()
            }
            fun boolean(key: String) = when (values.getValue(key)) {
                "true" -> true
                "false" -> false
                else -> throw IllegalArgumentException("Invalid setting")
            }
            return NativeAppSettingsSnapshot(
                values.getValue("language"), values.getValue("theme"),
                int("textSize"), int("lineSpacing"), boolean("strongText"), boolean("adjustableMenus")
            )
        }
    }

    init {
        require(language in languages && theme in themes && textSize in 0..3 && lineSpacing in 0..2)
    }

    fun encode(): ByteArray = listOf(
        HEADER, "language=$language", "theme=$theme", "textSize=$textSize",
        "lineSpacing=$lineSpacing", "strongText=$strongText", "adjustableMenus=$adjustableMenus"
    ).joinToString("\n", postfix = "\n").toByteArray(Charsets.UTF_8)
}
