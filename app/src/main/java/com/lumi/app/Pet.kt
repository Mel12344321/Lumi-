package com.lumi.app

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

object Fase {
    const val FILHOTA = 0
    const val ADULTA = 1
    const val CORTEJO = 2
    const val GESTANTE = 3
    const val FILHOTES = 4
}

/** Tudo o que a Lumi "é": status, fase da vida, diário. Fica salvo no celular. */
object Pet {
    private var prefs: SharedPreferences? = null
    private val cal: Calendar = Calendar.getInstance()

    var vida = 100f
    var fome = 20f
    var energia = 90f
    var estresse = 0f
    var confianca = 30f
    var fase = Fase.FILHOTA
    var faseMin = 0f
    var geracao = 1
    var filhotes = 0
    var dormindo = false
    var crescer = true
    var rapido = false
    var pausada = true
    var acessorio = 0
    var velocidade = 1
    var lastMs = 0L

    private var diario = ArrayList<String>()
    private var avisouFome = false
    private var ultimoTombo = 0L

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("lumi", Context.MODE_PRIVATE)
        prefs = p
        if (!p.contains("lastMs")) {
            lastMs = System.currentTimeMillis()
            log("A Lumi chegou! Uma filhotinha de lobo, branca e cinza.")
            save()
            return
        }
        vida = p.getFloat("vida", 100f)
        fome = p.getFloat("fome", 20f)
        energia = p.getFloat("energia", 90f)
        estresse = p.getFloat("estresse", 0f)
        confianca = p.getFloat("confianca", 30f)
        fase = p.getInt("fase", Fase.FILHOTA)
        faseMin = p.getFloat("faseMin", 0f)
        geracao = p.getInt("geracao", 1)
        filhotes = p.getInt("filhotes", 0)
        dormindo = p.getBoolean("dormindo", false)
        crescer = p.getBoolean("crescer", true)
        rapido = p.getBoolean("rapido", false)
        pausada = p.getBoolean("pausada", true)
        acessorio = p.getInt("acessorio", 0)
        velocidade = p.getInt("velocidade", 1)
        lastMs = p.getLong("lastMs", System.currentTimeMillis())
        val d = p.getString("diario", "") ?: ""
        diario = ArrayList<String>(d.split("\n").filter { it.isNotBlank() })
    }

    fun save() {
        val p = prefs ?: return
        p.edit()
            .putFloat("vida", vida)
            .putFloat("fome", fome)
            .putFloat("energia", energia)
            .putFloat("estresse", estresse)
            .putFloat("confianca", confianca)
            .putInt("fase", fase)
            .putFloat("faseMin", faseMin)
            .putInt("geracao", geracao)
            .putInt("filhotes", filhotes)
            .putBoolean("dormindo", dormindo)
            .putBoolean("crescer", crescer)
            .putBoolean("rapido", rapido)
            .putBoolean("pausada", pausada)
            .putInt("acessorio", acessorio)
            .putInt("velocidade", velocidade)
            .putLong("lastMs", lastMs)
            .putString("diario", diario.joinToString("\n"))
            .apply()
    }

    // ---------- diário ----------

    fun log(texto: String) {
        diario.add("${System.currentTimeMillis()}|$texto")
        while (diario.size > 80) diario.removeAt(0)
    }

    fun entradas(max: Int = 30): List<String> {
        val f = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR"))
        return diario.asReversed().take(max).map {
            val i = it.indexOf('|')
            if (i < 0) it else f.format(Date(it.substring(0, i).toLongOrNull() ?: 0L)) + "  " + it.substring(i + 1)
        }
    }

    // ---------- tempo ----------

    fun retomar(now: Long) {
        if (pausada) {
            pausada = false
            lastMs = now
        }
    }

    fun guardar(now: Long) {
        advance(now)
        pausada = true
        save()
    }

    /**
     * Calcula tudo o que aconteceu desde a última vez. Funciona igual se passaram
     * 5 segundos ou 5 horas (tela desligada): o app só faz a conta quando alguém olha.
     */
    fun advance(now: Long) {
        if (pausada) {
            lastMs = now
            return
        }
        var gap = (now - lastMs) / 60000f
        if (gap < 0.05f) return
        if (gap > 10080f) gap = 10080f
        var clock = now - (gap * 60000f).toLong()
        var left = gap
        while (left > 0.0001f) {
            val dt = minOf(left, 5f)
            clock += (dt * 60000f).toLong()
            cal.timeInMillis = clock
            step(dt, cal.get(Calendar.HOUR_OF_DAY))
            left -= dt
        }
        lastMs = now
    }

    private fun step(dt: Float, hora: Int) {
        val madrugada = hora in 0..5
        if (!dormindo && (madrugada || energia < 10f)) dormindo = true
        else if (dormindo && !madrugada && energia >= 45f) dormindo = false

        if (dormindo) {
            fome += 0.04f * dt
            energia += 0.45f * dt
            estresse -= 0.40f * dt
        } else {
            fome += 0.12f * dt
            energia -= 0.09f * dt
            if (fome > 70f) estresse += 0.15f * dt
            if (energia < 20f) estresse += 0.10f * dt
            if (fome <= 70f && energia >= 20f) estresse -= 0.12f * dt
        }
        if (fome > 85f) confianca -= 0.03f * dt
        if (estresse > 70f) confianca -= 0.02f * dt
        if (fome >= 95f || energia <= 2f) vida -= 0.25f * dt
        else if (fome < 60f && estresse < 60f) vida += 0.06f * dt
        ajustar()

        if (fome >= 85f && !avisouFome) {
            avisouFome = true
            log("A Lumi ficou com muita fome.")
        } else if (fome < 60f) {
            avisouFome = false
        }

        if (crescer) {
            faseMin += if (rapido) dt * 60f else dt
            avancarFase()
        }
    }

    private fun avancarFase() {
        when (fase) {
            Fase.FILHOTA -> if (faseMin >= 4320f) {
                fase = Fase.ADULTA; faseMin = 0f
                log("A Lumi cresceu e agora é adulta!")
            }
            Fase.ADULTA -> if (faseMin >= 360f && confianca >= 60f) {
                fase = Fase.CORTEJO; faseMin = 0f
                log("Um lobinho apareceu para conhecer a Lumi.")
            }
            Fase.CORTEJO -> if (faseMin >= 720f) {
                fase = Fase.GESTANTE; faseMin = 0f
                log("A Lumi está esperando filhotinhos!")
            }
            Fase.GESTANTE -> if (faseMin >= 1440f) {
                fase = Fase.FILHOTES; faseMin = 0f
                filhotes = Random.nextInt(1, 4)
                log("Nasceram $filhotes filhotinho(s)!")
            }
            Fase.FILHOTES -> if (faseMin >= 2880f) heranca()
        }
    }

    private fun heranca() {
        geracao += 1
        fase = Fase.FILHOTA
        faseMin = 0f
        filhotes = 0
        fome = 30f; energia = 90f; estresse = 0f; vida = 100f
        confianca = maxOf(confianca, 40f)
        log("Uma das filhotinhas herdou o lugar da Lumi (geração $geracao). As outras foram morar na floresta.")
    }

    fun reiniciar() {
        vida = 100f; fome = 20f; energia = 90f; estresse = 0f; confianca = 30f
        fase = Fase.FILHOTA; faseMin = 0f; geracao = 1; filhotes = 0; dormindo = false
        lastMs = System.currentTimeMillis()
        log("Recomeço: uma nova filhotinha chegou.")
        save()
    }

    private fun ajustar() {
        vida = vida.coerceIn(1f, 100f)
        fome = fome.coerceIn(0f, 100f)
        energia = energia.coerceIn(0f, 100f)
        estresse = estresse.coerceIn(0f, 100f)
        confianca = confianca.coerceIn(0f, 100f)
    }

    // ---------- o que você faz com ela ----------

    fun cutucar() {
        estresse += if (dormindo) 4f else 2f
        ajustar(); save()
    }

    /** Devolve true se ela gostou. Estressada, ela não aceita direito. */
    fun carinho(): Boolean {
        val gostou = estresse < 70f
        if (gostou) {
            confianca += 3f; estresse -= 5f
        } else {
            confianca += 0.5f; estresse -= 1f
        }
        ajustar(); save()
        return gostou
    }

    fun tapa() {
        confianca -= 6f; estresse += 25f; vida -= 3f
        ajustar(); save()
    }

    fun arrastar() {
        estresse += 3f
        ajustar()
    }

    fun comer() {
        fome -= 45f; confianca += 1f; estresse -= 3f
        ajustar(); save()
    }

    fun brincar() {
        energia -= 8f; fome += 3f; confianca += 1.5f; estresse -= 10f
        ajustar(); save()
    }

    fun tombo(forca: Float) {
        vida -= forca
        estresse += forca * 1.5f
        ajustar()
        val agora = System.currentTimeMillis()
        if (forca >= 8f && agora - ultimoTombo > 60000L) {
            ultimoTombo = agora
            log("A Lumi levou um tombo feio e ficou assustada.")
        }
        save()
    }

    // ---------- textos ----------

    fun humor(): String = when {
        dormindo -> "dormindo"
        vida < 30f -> "fraquinha"
        fome > 80f -> "com muita fome"
        estresse >= 70f -> "estressada"
        energia < 20f -> "cansada"
        confianca >= 70f -> "muito feliz com você"
        else -> "tranquila"
    }

    fun nomeFase(): String = when (fase) {
        Fase.FILHOTA -> "Filhotinha"
        Fase.ADULTA -> "Adulta"
        Fase.CORTEJO -> "Adulta, recebendo uma visita"
        Fase.GESTANTE -> "Esperando filhotinhos"
        else -> "Mamãe com filhotinhos"
    }

    fun fatorVelocidade(): Float = when (velocidade) {
        0 -> 0.5f
        2 -> 2f
        else -> 1f
    }

    fun nomeVelocidade(): String = when (velocidade) {
        0 -> "devagar"
        2 -> "rápida"
        else -> "normal"
    }

    fun proximaEtapa(): String {
        if (!crescer) return "O crescimento está desligado: a Lumi continua como está."
        if (fase == Fase.ADULTA && confianca < 60f) {
            return "Para ter filhotinhos, a confiança precisa chegar a 60 (agora está em ${confianca.toInt()}). Faça carinho!"
        }
        val alvo = when (fase) {
            Fase.FILHOTA -> 4320f
            Fase.ADULTA -> 360f
            Fase.CORTEJO -> 720f
            Fase.GESTANTE -> 1440f
            else -> 2880f
        }
        var falta = (alvo - faseMin).coerceAtLeast(0f)
        if (rapido) falta /= 60f
        val txt = when {
            falta < 60f -> "${falta.toInt() + 1} min"
            falta < 1440f -> "${(falta / 60f).toInt() + 1} h"
            else -> "${(falta / 1440f).toInt() + 1} dia(s)"
        }
        return "Próxima etapa da vida em até $txt."
    }
}
