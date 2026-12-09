package com.music.bitchord.playback.audio

import android.content.Context
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Reverb rooms. Values are a Freeverb-style tuning: size scale, feedback, damping, pre-delay ms, wet gain. */
enum class ReverbPreset(
    val label: String,
    val size: Float,
    val feedback: Float,
    val damp: Float,
    val preMs: Float,
    val wet: Float,
) {
    NONE("None", 1f, 0.5f, 0.5f, 0f, 0f),
    SMALL("Small Room", 0.45f, 0.76f, 0.45f, 3f, 1.8f),
    HALL("Concert Hall", 1.0f, 0.88f, 0.25f, 18f, 2.2f),
    STADIUM("Stadium", 1.9f, 0.93f, 0.30f, 45f, 2.4f),
    PLATE("Plate", 0.65f, 0.90f, 0.08f, 6f, 2.0f),
    SPRING("Spring", 0.38f, 0.86f, 0.15f, 0f, 2.0f),
}

/** Everything the advanced audio screen controls. Immutable; swapped whole. */
data class FxParams(
    val eightD: Boolean = false,
    /** 0..1, slow to fast orbit. */
    val orbit: Float = 0.4f,
    /** 0..1, how much room the 8D sound sits in. */
    val ambience: Float = 0.3f,
    val reverb: ReverbPreset = ReverbPreset.NONE,
    /** 0..1, Subtle to Lush. */
    val reverbAmount: Float = 0.4f,
    val dynamics: Boolean = false,
    /** 0..1, how hard the compressor works. */
    val dynamicsAmount: Float = 0.4f,
) {
    val active: Boolean get() = eightD || reverb != ReverbPreset.NONE || dynamics

    fun toJson(): JSONObject = JSONObject()
        .put("eightD", eightD).put("orbit", orbit.toDouble()).put("ambience", ambience.toDouble())
        .put("reverb", reverb.name).put("reverbAmount", reverbAmount.toDouble())
        .put("dynamics", dynamics).put("dynamicsAmount", dynamicsAmount.toDouble())

    companion object {
        fun fromJson(o: JSONObject): FxParams = FxParams(
            eightD = o.optBoolean("eightD", false),
            orbit = o.optDouble("orbit", 0.4).toFloat().coerceIn(0f, 1f),
            ambience = o.optDouble("ambience", 0.3).toFloat().coerceIn(0f, 1f),
            reverb = runCatching { ReverbPreset.valueOf(o.optString("reverb", "NONE")) }.getOrDefault(ReverbPreset.NONE),
            reverbAmount = o.optDouble("reverbAmount", 0.4).toFloat().coerceIn(0f, 1f),
            dynamics = o.optBoolean("dynamics", false),
            dynamicsAmount = o.optDouble("dynamicsAmount", 0.4).toFloat().coerceIn(0f, 1f),
        )
    }
}

/** Settings holder for the advanced audio effects, persisted on its own small prefs file. */
object WavrFx {
    @Volatile
    var params: FxParams = FxParams()
        private set

    private val _flow = MutableStateFlow(FxParams())
    val flow: StateFlow<FxParams> = _flow

    private val _presets = MutableStateFlow<List<Pair<String, FxParams>>>(emptyList())
    val presets: StateFlow<List<Pair<String, FxParams>>> = _presets

    private var appContext: Context? = null

    fun attach(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val prefs = appContext!!.getSharedPreferences("wavr_fx", Context.MODE_PRIVATE)
        runCatching {
            prefs.getString("current", null)?.let { set(FxParams.fromJson(JSONObject(it)), persist = false) }
        }
        runCatching {
            val arr = JSONArray(prefs.getString("presets", "[]"))
            _presets.value = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                o.getString("name") to FxParams.fromJson(o.getJSONObject("params"))
            }
        }
    }

    fun update(change: (FxParams) -> FxParams) = set(change(params), persist = true)

    private fun set(next: FxParams, persist: Boolean) {
        params = next
        _flow.value = next
        if (persist) {
            appContext?.getSharedPreferences("wavr_fx", Context.MODE_PRIVATE)
                ?.edit()?.putString("current", next.toJson().toString())?.apply()
        }
    }

    fun savePreset(name: String) {
        val clean = name.trim().ifEmpty { "Preset ${_presets.value.size + 1}" }.take(32)
        _presets.value = _presets.value.filter { it.first != clean } + (clean to params)
        persistPresets()
    }

    fun deletePreset(name: String) {
        _presets.value = _presets.value.filter { it.first != name }
        persistPresets()
    }

    fun apply(p: FxParams) = set(p, persist = true)

    private fun persistPresets() {
        val arr = JSONArray()
        _presets.value.forEach { (n, p) -> arr.put(JSONObject().put("name", n).put("params", p.toJson())) }
        appContext?.getSharedPreferences("wavr_fx", Context.MODE_PRIVATE)
            ?.edit()?.putString("presets", arr.toString())?.apply()
    }
}

/** Freeverb-style stereo reverb core (8 combs + 4 allpasses per side). */
internal class ReverbCore {
    private val combBase = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
    private val apBase = intArrayOf(556, 441, 341, 225)
    private var combBuf = Array(16) { FloatArray(1) }
    private var combLen = IntArray(16) { 1 }
    private var combIdx = IntArray(16)
    private var combStore = FloatArray(16)
    private var apBuf = Array(8) { FloatArray(1) }
    private var apLen = IntArray(8) { 1 }
    private var apIdx = IntArray(8)
    private var pre = FloatArray(1)
    private var preIdx = 0
    private var preLen = 1
    private var sr = 44100
    private var appliedSize = -1f
    private var feedback = 0.8f
    private var damp = 0.3f
    var outL = 0f
    var outR = 0f

    fun configure(sampleRate: Int) {
        sr = sampleRate
        val k = sampleRate / 44100f
        combBuf = Array(16) { i -> FloatArray(((combBase[i % 8] + if (i >= 8) 23 else 0) * k * 2.0f).toInt() + 8) }
        apBuf = Array(8) { i -> FloatArray(((apBase[i % 4] + if (i >= 4) 23 else 0) * k).toInt() + 8) }
        pre = FloatArray((sampleRate * 0.12f).toInt() + 8)
        appliedSize = -1f
        setup(1f, 0.8f, 0.3f, 0f)
    }

    fun setup(size: Float, fb: Float, dampIn: Float, preMs: Float) {
        feedback = fb
        damp = dampIn
        preLen = (sr * preMs / 1000f).toInt().coerceIn(0, pre.size - 1)
        if (size != appliedSize) {
            appliedSize = size
            val k = sr / 44100f
            for (i in 0 until 16) {
                combLen[i] = (((combBase[i % 8] + if (i >= 8) 23 else 0) * k * size).toInt()).coerceIn(8, combBuf[i].size)
                combBuf[i].fill(0f)
                combIdx[i] = 0
                combStore[i] = 0f
            }
            for (i in 0 until 8) {
                apLen[i] = (((apBase[i % 4] + if (i >= 4) 23 else 0) * k).toInt()).coerceIn(8, apBuf[i].size)
                apBuf[i].fill(0f)
                apIdx[i] = 0
            }
        }
    }

    fun reset() {
        for (b in combBuf) b.fill(0f)
        for (b in apBuf) b.fill(0f)
        pre.fill(0f)
        combStore.fill(0f)
        appliedSize = -1f
    }

    fun process(mono: Float) {
        var x = mono
        if (preLen > 0) {
            val d = pre[preIdx]
            pre[preIdx] = mono
            preIdx = (preIdx + 1) % preLen
            x = d
        }
        val input = x * 0.03f
        var l = 0f
        var r = 0f
        for (i in 0 until 16) {
            val buf = combBuf[i]
            val idx = combIdx[i]
            val o = buf[idx]
            combStore[i] = o * (1f - damp) + combStore[i] * damp
            buf[idx] = input + combStore[i] * feedback
            combIdx[i] = if (idx + 1 >= combLen[i]) 0 else idx + 1
            if (i < 8) l += o else r += o
        }
        for (i in 0 until 8) {
            val buf = apBuf[i]
            val idx = apIdx[i]
            val bo = buf[idx]
            val inp = if (i < 4) l else r
            val out = -inp + bo
            buf[idx] = inp + bo * 0.5f
            apIdx[i] = if (idx + 1 >= apLen[i]) 0 else idx + 1
            if (i < 4) l = out else r = out
        }
        outL = l
        outR = r
    }
}

/**
 * wavr's advanced audio stage: 8D orbit, reverb rooms and a compressor, in that order.
 * Stereo only. Bypasses (leaves the block untouched) while nothing is switched on.
 */
class WavrFxProcessor : FloatAudioProcessor {
    private var sr = 0
    private var channels = 0
    private val room = ReverbCore()
    private val amb = ReverbCore()
    private var phase = 0.0
    private var lp = 0f
    private val itd = FloatArray(128)
    private var itdIdx = 0
    private var env = 0f
    private var gainSmooth = 1f
    private var wasActive = false

    val isActive: Boolean get() = WavrFx.params.active && channels == 2

    override fun configure(sampleRate: Int, channelCount: Int) {
        sr = sampleRate
        channels = channelCount
        if (sampleRate > 0) {
            room.configure(sampleRate)
            amb.configure(sampleRate)
            amb.setup(1.0f, 0.86f, 0.3f, 12f)
        }
        flush()
    }

    override fun process(block: AudioBlock) {
        val p = WavrFx.params
        if (!p.active || channels != 2 || sr <= 0 || block.channelCount != 2 || block.frameCount == 0) {
            if (wasActive) { flush(); wasActive = false }
            return
        }
        wasActive = true
        val s = block.samples
        val frames = block.frameCount
        val rv = p.reverb
        val doRoom = rv != ReverbPreset.NONE
        if (doRoom) room.setup(rv.size, rv.feedback, rv.damp, rv.preMs)
        val wet = p.reverbAmount * rv.wet
        val dry = 1f - 0.35f * p.reverbAmount
        val ambWet = p.ambience * 2.2f
        val periodSec = 24f - p.orbit * 21f
        val step = 1.0 / (periodSec * sr)
        val maxItd = (0.0006f * sr).toInt().coerceIn(1, itd.size - 2)

        // Compressor constants.
        val thrDb = -12f - p.dynamicsAmount * 14f
        val ratio = 2f + p.dynamicsAmount * 4f
        val makeupDb = -thrDb * (1f - 1f / ratio) * 0.5f
        val att = 1f - exp(-1f / (0.010f * sr))
        val rel = 1f - exp(-1f / (0.120f * sr))

        var i = 0
        val n = frames * 2
        while (i < n) {
            var l = s[i]
            var r = s[i + 1]

            if (p.eightD) {
                val m = (l + r) * 0.5f
                val side = (l - r) * 0.5f
                val th = (phase * 2.0 * PI).toFloat()
                val sinT = sin(th)
                val cosT = cos(th)
                val back = (1f - cosT) * 0.5f
                lp += (0.25f + 0.75f * (1f - back)) * (m - lp)
                val src = lp
                itd[itdIdx] = src
                val ang = (sinT + 1f) * (PI.toFloat() / 4f)
                val gl = cos(ang) * 1.4142f
                val gr = sin(ang) * 1.4142f
                val d = (abs(sinT) * maxItd).toInt()
                val delayed = itd[(itdIdx - d + itd.size) % itd.size]
                itdIdx = (itdIdx + 1) % itd.size
                val posL = (if (sinT > 0f) delayed else src) * gl
                val posR = (if (sinT < 0f) delayed else src) * gr
                l = posL + side * 0.4f
                r = posR - side * 0.4f
                if (ambWet > 0f) {
                    amb.process(src)
                    l += amb.outL * ambWet
                    r += amb.outR * ambWet
                }
                phase += step
                if (phase >= 1.0) phase -= 1.0
            }

            if (doRoom) {
                room.process((l + r) * 0.5f)
                l = l * dry + room.outL * wet
                r = r * dry + room.outR * wet
            }

            if (p.dynamics) {
                val level = max(abs(l), abs(r))
                env += (if (level > env) att else rel) * (level - env)
                val envDb = 20f * ln(env + 1e-6f) / 2.302585f
                val over = envDb - thrDb
                val grDb = if (over > 0f) over * (1f - 1f / ratio) else 0f
                val target = exp((makeupDb - grDb) * 0.11512925f)
                gainSmooth += 0.01f * (target - gainSmooth)
                l *= gainSmooth
                r *= gainSmooth
            }

            s[i] = l
            s[i + 1] = r
            i += 2
        }
    }

    override fun flush() {
        room.reset()
        amb.reset()
        itd.fill(0f)
        itdIdx = 0
        lp = 0f
        env = 0f
        gainSmooth = 1f
    }

    override fun reset() {
        flush()
        phase = 0.0
    }
}
