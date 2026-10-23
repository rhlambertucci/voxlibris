package org.voxlibris.experiment

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*
import java.io.File

/** DISCARDABLE measurement panel. No library, book import, or product UI. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var voice: Spinner
    private val poll = object : Runnable {
        override fun run() {
            status.text = NarrationService.status
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        if (Build.VERSION.SDK_INT >= 35) {
            page.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                v.setPadding(24 + bars.left, 24 + bars.top, 24 + bars.right, 24 + bars.bottom)
                insets
            }
        }
        fun text(value: String, size: Float) {
            page.addView(TextView(this).apply { text = value; textSize = size; setPadding(0, 8, 0, 8) })
        }
        text("VoxLibris · ensaio Android", 25f)
        text("PROTÓTIPO DESCARTÁVEL · S24 FE\nSíntese local; sem acesso à internet. Resultados ainda precisam de audição e testes físicos.", 15f)
        voice = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Alex · principal", "Santa · secundária", "Dora · feminina"))
        }
        page.addView(voice)
        fun button(label: String, action: String, mode: String = "reference",
                   seconds: Int = 0, extras: Map<String, Any> = emptyMap()) {
            page.addView(Button(this).apply {
                text = label
                minHeight = 52
                setOnClickListener { send(action, mode, seconds, extras) }
            })
        }
        button("1 · Preparar arquivos locais (uma vez)", "prepare")
        button("Ensaio curto · trechos agrupados", "start", "short")
        button("Primeiro áudio · sentença curta de 15–20 palavras", "start", "first-audio")
        button("Iniciar 30 min · referência 1,15", "start")
        button("Iniciar 10 min · reprodução 2×", "start", "fast")
        text("Bancada híbrida · protótipo descartável", 17f)
        button("Preparar 5 min de áudio", "prepare-bench", extras = mapOf("minutes" to 5, "label" to "5min"))
        button("Preparar 30 min de áudio", "prepare-bench", extras = mapOf("minutes" to 30, "label" to "30min"))
        button("Preparar 1 capítulo (10 min)", "prepare-bench", extras = mapOf("minutes" to 10, "label" to "chapter"))
        button("Reproduzir preparado · 30 min a 2,0×", "play-prepared", seconds = 1800,
            extras = mapOf("folder" to "30min", "speed" to 2f, "loop" to true))
        val row = LinearLayout(this)
        for ((label, action) in listOf("Pausar" to "pause", "Retomar" to "resume", "Encerrar" to "stop")) {
            row.addView(Button(this).apply {
                text = label
                setOnClickListener { send(action) }
            }, LinearLayout.LayoutParams(0, 56, 1f))
        }
        page.addView(row)
        button("Retomar ponto salvo após reabrir", "restore")
        button("Carregar motor · próxima tentativa quente", "warm")
        button("Descarregar motor · próxima tentativa fria", "unload")
        page.addView(Button(this).apply {
            text = "Exportar registros de todas as sessões"
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    type = "application/x-ndjson"
                    addCategory(Intent.CATEGORY_OPENABLE)
                    putExtra(Intent.EXTRA_TITLE, "voxlibris-ensaio-${System.currentTimeMillis()}.jsonl")
                }, 42)
            }
        })
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.rgb(25, 45, 40))
            setPadding(0, 16, 0, 16)
            setTextIsSelectable(true)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        page.addView(status)
        text("Preparação não entra no tempo até o primeiro áudio. O teste curto também precisa gerar áudio no celular. Pause antes de trocar voz ou modo. Exportação e USB são opcionais durante a leitura offline.", 14f)
        setContentView(ScrollView(this).apply { addView(page) })
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        handleExperimentIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleExperimentIntent(intent)
    }

    private fun handleExperimentIntent(intent: Intent) {
        val action = intent.getStringExtra("experiment_action") ?: return
        val seconds = intent.getIntExtra("limit_seconds", 0)
        val selectedVoice = intent.getIntExtra("voice_index", 0).coerceIn(0, 2)
        voice.setSelection(selectedVoice)
        val extras = HashMap<String, Any>()
        if (intent.hasExtra("prepare_minutes")) extras["minutes"] = intent.getIntExtra("prepare_minutes", 5)
        if (intent.hasExtra("prepare_speed")) extras["speed"] = intent.getFloatExtra("prepare_speed", 1.15f)
        if (intent.hasExtra("prepare_label")) extras["label"] = intent.getStringExtra("prepare_label") ?: "5min"
        if (intent.hasExtra("prepared_folder")) extras["folder"] = intent.getStringExtra("prepared_folder") ?: "5min"
        if (intent.hasExtra("prepared_speed")) extras["speed"] = intent.getFloatExtra("prepared_speed", 2f)
        if (intent.hasExtra("prepared_loop")) extras["loop"] = intent.getBooleanExtra("prepared_loop", false)
        send(action, intent.getStringExtra("mode") ?: "short", seconds, extras)
        intent.removeExtra("experiment_action")
    }

    private fun send(action: String, mode: String = "reference", seconds: Int = 0,
                     extras: Map<String, Any> = emptyMap()) {
        val sid = listOf(43, 44, 42)[voice.selectedItemPosition]
        val intent = Intent(this, NarrationService::class.java).apply {
            this.action = action
            putExtra("mode", mode)
            putExtra("sid", sid)
            putExtra("command_ns", System.nanoTime())
            if (seconds > 0) putExtra("limit_seconds", seconds)
            extras.forEach { (key, value) ->
                when (value) {
                    is Int -> putExtra(key, value)
                    is Float -> putExtra(key, value)
                    is Boolean -> putExtra(key, value)
                    else -> putExtra(key, value.toString())
                }
            }
        }
        startForegroundService(intent)
    }

    override fun onResume() { super.onResume(); handler.post(poll) }
    override fun onPause() { handler.removeCallbacks(poll); super.onPause() }

    @Deprecated("Prototype uses platform document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 42 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { out ->
            File(filesDir, "logs").listFiles()?.sortedBy { it.name }?.forEach { file ->
                file.bufferedReader(Charsets.UTF_8).useLines { lines -> lines.forEach { out.appendLine(it) } }
            }
        }
        Toast.makeText(this, "Registros exportados", Toast.LENGTH_SHORT).show()
    }
}
