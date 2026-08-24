package br.com.anderson.techrace

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val actionUsbPermission = "br.com.anderson.techrace.USB_PERMISSION"
    private lateinit var usbManager: UsbManager
    private var port: UsbSerialPort? = null
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var polling = false

    private lateinit var status: TextView
    private lateinit var live: TextView
    private lateinit var raw: TextView
    private lateinit var btnConnect: Button
    private lateinit var btnPoll: Button
    private lateinit var btnAuto: Button

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == actionUsbPermission) {
                val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device != null) {
                    openDevice(device)
                } else {
                    setStatus("Permissão USB negada")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        registerReceiver(usbReceiver, IntentFilter(actionUsbPermission), RECEIVER_NOT_EXPORTED)
        buildUi()
    }

    override fun onDestroy() {
        polling = false
        try { port?.close() } catch (_: Exception) {}
        ioExecutor.shutdownNow()
        unregisterReceiver(usbReceiver)
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val title = TextView(this).apply {
            text = "TechRace Android V1"
            textSize = 24f
        }
        content.addView(title)

        status = TextView(this).apply { text = "Desconectado"; textSize = 16f }
        content.addView(status)

        live = TextView(this).apply {
            text = "RPM: --\nInjeção: --\nCorreção: --\nMAP: --\nLambda: --\nTemp RAW: --\nRAW4/RAW6: --"
            textSize = 20f
            setPadding(0, 24, 0, 24)
        }
        content.addView(live)

        raw = TextView(this).apply {
            text = "RX HEX: --"
            textSize = 14f
            setTextIsSelectable(true)
        }
        content.addView(raw)

        btnConnect = Button(this).apply {
            text = "Conectar USB"
            setOnClickListener { findAndConnect() }
        }
        content.addView(btnConnect)

        btnPoll = Button(this).apply {
            text = "Ler uma vez"
            isEnabled = false
            setOnClickListener { pollOnce() }
        }
        content.addView(btnPoll)

        btnAuto = Button(this).apply {
            text = "Iniciar leitura contínua"
            isEnabled = false
            setOnClickListener {
                polling = !polling
                text = if (polling) "Parar leitura contínua" else "Iniciar leitura contínua"
                if (polling) schedulePoll()
            }
        }
        content.addView(btnAuto)

        val btnSonda = Button(this).apply {
            text = "Programar Sonda/RPM"
            isEnabled = false
            tag = "write"
            setOnClickListener {
                confirmWrite(
                    "Programar Sonda/RPM",
                    "Este comando grava/inicia aprendizado no módulo. Use somente com o motor nas condições corretas.",
                    TechRaceProtocol.PROGRAM_SONDA_RPM
                )
            }
        }
        content.addView(btnSonda)

        val btnMap = Button(this).apply {
            text = "Programar MAP"
            isEnabled = false
            tag = "write"
            setOnClickListener {
                confirmWrite(
                    "Programar MAP",
                    "Este comando grava/inicia aprendizado no módulo. Não acelere sem a lógica de calibração confirmada.",
                    TechRaceProtocol.PROGRAM_MAP
                )
            }
        }
        content.addView(btnMap)

        val note = TextView(this).apply {
            text = "V1 diagnóstica: mostra RX bruto e telemetria. Temperatura ainda é exibida em RAW. Os botões de programação exigem confirmação."
            textSize = 13f
            setPadding(0, 24, 0, 0)
        }
        content.addView(note)

        setContentView(root)
    }

    private fun setWriteButtonsEnabled(enabled: Boolean) {
        val root = (findViewById<View>(android.R.id.content) as? android.view.ViewGroup) ?: return
        fun walk(v: View) {
            if (v is Button && v.tag == "write") v.isEnabled = enabled
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
    }

    private fun findAndConnect() {
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        if (drivers.isEmpty()) {
            setStatus("Nenhum conversor USB-serial detectado")
            return
        }
        val driver = drivers.first()
        val device = driver.device
        if (!usbManager.hasPermission(device)) {
            val flags = PendingIntent.FLAG_MUTABLE
            val permissionIntent = PendingIntent.getBroadcast(this, 0, Intent(actionUsbPermission), flags)
            usbManager.requestPermission(device, permissionIntent)
            setStatus("Aguardando permissão USB...")
            return
        }
        openDevice(device)
    }

    private fun openDevice(device: UsbDevice) {
        ioExecutor.execute {
            try {
                val driver = UsbSerialProber.getDefaultProber().probeDevice(device)
                    ?: throw IllegalStateException("Driver USB-serial não reconhecido")
                val connection = usbManager.openDevice(device)
                    ?: throw IllegalStateException("Não foi possível abrir USB")
                val p = driver.ports.first()
                p.open(connection)
                p.setParameters(
                    TechRaceProtocol.BAUD_RATE,
                    8,
                    UsbSerialPort.STOPBITS_1,
                    UsbSerialPort.PARITY_NONE
                )
                port = p
                mainHandler.post {
                    setStatus("Conectado: ${device.productName ?: device.deviceName} @ 19200 8N1")
                    btnPoll.isEnabled = true
                    btnAuto.isEnabled = true
                    setWriteButtonsEnabled(true)
                }
            } catch (e: Exception) {
                mainHandler.post { setStatus("Erro: ${e.message}") }
            }
        }
    }

    private fun schedulePoll() {
        if (!polling) return
        pollOnce(onDone = {
            mainHandler.postDelayed({ schedulePoll() }, 250)
        })
    }

    private fun pollOnce(onDone: (() -> Unit)? = null) {
        val p = port ?: return
        ioExecutor.execute {
            try {
                p.write(TechRaceProtocol.READ_LIVE_10, 500)
                Thread.sleep(25)
                val buffer = ByteArray(128)
                val n = p.read(buffer, 250)
                val rx = if (n > 0) buffer.copyOf(n) else byteArrayOf()
                mainHandler.post { showResponse(rx) }
            } catch (e: Exception) {
                mainHandler.post { setStatus("Falha de leitura: ${e.message}") }
            } finally {
                onDone?.invoke()
            }
        }
    }

    private fun showResponse(rx: ByteArray) {
        raw.text = "RX HEX (${rx.size} bytes): ${TechRaceProtocol.toHex(rx)}"
        val payload = TechRaceProtocol.extractLivePayload(rx)
        if (payload == null) {
            live.text = "Resposta ainda não reconhecida como payload de 10 bytes.\nVeja RX HEX para ajustarmos o parser."
            return
        }
        try {
            val d = TechRaceDecoder.decode(payload)
            live.text = String.format(
                Locale.US,
                "RPM: %.0f rpm\nInjeção: %.3f ms\nCorreção: %.2f %%\nMAP: %.3f V\nLambda: %d mV\nTemp RAW: %d\nRAW4/RAW6: %d / %d\nPayload: %s",
                d.rpm, d.injectionMs, d.correctionPercent, d.mapVoltage,
                d.lambdaMv, d.temperatureRaw, d.raw4, d.raw6,
                TechRaceProtocol.toHex(payload)
            )
        } catch (e: Exception) {
            live.text = "Erro ao decodificar: ${e.message}"
        }
    }

    private fun confirmWrite(title: String, message: String, frame: ByteArray) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage("$message\n\nTX: ${TechRaceProtocol.toHex(frame)}")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Enviar") { _, _ -> sendFrame(frame) }
            .show()
    }

    private fun sendFrame(frame: ByteArray) {
        val p = port ?: return
        ioExecutor.execute {
            try {
                p.write(frame, 500)
                mainHandler.post { setStatus("Comando enviado: ${TechRaceProtocol.toHex(frame)}") }
            } catch (e: Exception) {
                mainHandler.post { setStatus("Falha ao enviar: ${e.message}") }
            }
        }
    }

    private fun setStatus(text: String) {
        status.text = text
    }
}
