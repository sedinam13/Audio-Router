package com.example.audiorouter

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import org.lsposed.hiddenapibypass.HiddenApiBypass
import kotlin.system.exitProcess

// Runs as the "shell" user inside Shizuku. Tries to register a system audio policy
// that sends one app's audio (matched by UID) to one chosen output device.
class RouterService : IRouter.Stub() {
    private var policy: Any? = null
    private var am: AudioManager? = null

    init { HiddenApiBypass.addHiddenApiExemptions("L") }

    private val ctx: Context by lazy {
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("systemMain").invoke(null)
        at.getMethod("getSystemContext").invoke(thread) as Context
    }

    private fun call(o: Any, name: String, vararg a: Any?): Any? {
        val m = (o.javaClass.methods + o.javaClass.declaredMethods)
            .firstOrNull { it.name == name && it.parameterCount == a.size }
            ?: error("No method $name")
        m.isAccessible = true
        return m.invoke(o, *a)
    }

    override fun route(uid: Int, deviceType: Int): String {
        return try {
            stopInternal()
            val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am = audio
            val dev = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type == deviceType }
                ?: return "Output device type $deviceType not found. Is it connected?"

            val ruleB = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
                .getConstructor().newInstance()
            call(ruleB, "addMixRule", 4, uid) // 4 = RULE_MATCH_UID
            val rule = call(ruleB, "build")!!

            val mixB = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
                .getConstructor(rule.javaClass).newInstance(rule)
            call(mixB, "setFormat", AudioFormat.Builder()
                .setSampleRate(48000)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            call(mixB, "setRouteFlags", 1) // 1 = ROUTE_FLAG_RENDER
            call(mixB, "setDevice", dev)
            val mix = call(mixB, "build")!!

            val polB = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
                .getConstructor(Context::class.java).newInstance(ctx)
            call(polB, "addMix", mix)
            val pol = call(polB, "build")!!

            val res = call(audio, "registerAudioPolicy", pol)
            if (res == 0) { policy = pol; "OK: uid $uid -> ${dev.productName} (type $deviceType). Restart playback in that app." }
            else "registerAudioPolicy returned $res (0 = success)"
        } catch (t: Throwable) {
            var c: Throwable = t
            while (c.cause != null) c = c.cause!!
            "FAILED: ${c.javaClass.simpleName}: ${c.message}"
        }
    }

    private fun stopInternal() {
        val p = policy ?: return
        try { call(am!!, "unregisterAudioPolicy", p) } catch (_: Throwable) {}
        policy = null
    }

    override fun stop(): String { stopInternal(); return "Routing stopped" }

    override fun destroy() { stopInternal(); exitProcess(0) }
}
