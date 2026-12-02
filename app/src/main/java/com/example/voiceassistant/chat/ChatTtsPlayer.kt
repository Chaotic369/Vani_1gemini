package com.example.voiceassistant.chat
import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale
class ChatTtsPlayer(context: Context) {
private var ready = false
private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
ready = (status == TextToSpeech.SUCCESS)
if (ready) {
val res = tts.setLanguage(Locale.forLanguageTag("en-IN"))
if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
tts.language = Locale.US
}
}
}
fun speak(text: String) {
if (!ready || text.isBlank()) return
tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "msg_${System.currentTimeMillis()}")
}
fun stop() {
if (ready) tts.stop()
}
fun shutdown() {
tts.stop()
tts.shutdown()
}
}
