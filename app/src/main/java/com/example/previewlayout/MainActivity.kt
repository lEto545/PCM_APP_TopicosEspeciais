package com.example.previewlayout

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.CircularProgressIndicator
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {
    companion object {
        private const val DEVICE_NAME = "PCM-ESP32"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CYAN = 0xFF00E5FF.toInt()
        private const val MUTED = 0xFF5B606D.toInt()
        private const val IGNITION_GREEN = 0xFF00E676.toInt()
        private const val CLUTCH_AMBER = 0xFFFFB300.toInt()
        private const val BRAKE_RED = 0xFFFF3B30.toInt()
        private const val COOLING_CYAN = 0xFF00E5FF.toInt()
        private const val ECO_GREEN = 0xFF00E676.toInt()
        private const val SPORT_RED = 0xFFFF3B30.toInt()
        private const val CRUISE_BLUE = 0xFF40C4FF.toInt()
        private const val CAN_CUT_RED = 0xFFFF3B30.toInt()
    }

    private val adapter: BluetoothAdapter? by lazy {
        getSystemService(BluetoothManager::class.java)?.adapter
    }

    // Views from activity_main.xml that this activity reads or updates.
    private lateinit var mainLayout: View
    private lateinit var bleBadge: MaterialCardView
    private lateinit var bleLed: MaterialCardView
    private lateinit var bleStatusText: TextView
    private lateinit var bleConnectionText: TextView
    private lateinit var currentRpmText: TextView
    private lateinit var rpmProgress: CircularProgressIndicator
    private lateinit var gaugeUnitText: TextView
    private lateinit var gaugeRangeText: TextView
    private lateinit var peakRpmText: TextView
    private lateinit var coolantTemperatureText: TextView
    private lateinit var coolantProgress: ProgressBar
    private lateinit var tpsPercentText: TextView
    private lateinit var tpsProgress: ProgressBar
    private lateinit var ignitionLed: MaterialCardView
    private lateinit var ignitionStatusText: TextView
    private lateinit var clutchLed: MaterialCardView
    private lateinit var clutchStatusText: TextView
    private lateinit var brakeLed: MaterialCardView
    private lateinit var brakeStatusText: TextView
    private lateinit var coolingLed: MaterialCardView
    private lateinit var coolingStatusText: TextView
    private lateinit var ecoButton: MaterialCardView
    private lateinit var ecoLed: MaterialCardView
    private lateinit var ecoText: TextView
    private lateinit var normalButton: MaterialCardView
    private lateinit var normalLed: MaterialCardView
    private lateinit var normalText: TextView
    private lateinit var sportButton: MaterialCardView
    private lateinit var sportLed: MaterialCardView
    private lateinit var sportText: TextView
    private lateinit var cruiseButton: MaterialCardView
    private lateinit var cruiseLed: MaterialCardView
    private lateinit var cruiseText: TextView
    private lateinit var launchControlLed: MaterialCardView
    private lateinit var launchControlBadge: TextView

    private var socket: BluetoothSocket? = null
    private var discoveryReceiverRegistered = false
    private val connecting = AtomicBoolean(false)
    private var searching = false
    private var peakRpm = 0

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (requiredPermissions().all { grants[it] == true || hasPermission(it) }) {
            connectToPcm()
        } else {
            showStatus("PERMISSÃO NECESSÁRIA", false)
        }
    }

    private val foundReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = if (Build.VERSION.SDK_INT >= 33) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    } ?: return
                    if (runCatching { device.name == DEVICE_NAME }.getOrDefault(false)) {
                        stopDiscovery()
                        connect(device)
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    searching = false
                    if (socket?.isConnected != true && !connecting.get()) {
                        showStatus("PCM-ESP32 NÃO ENCONTRADO", false)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        bindViews()
        ViewCompat.setOnApplyWindowInsetsListener(mainLayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        bleBadge.setOnClickListener { connectToPcm() }
        setConnected(false)
        ensurePermissionsAndConnect()
    }

    private fun bindViews() {
        mainLayout = findViewById(R.id.main)
        bleBadge = findViewById(R.id.badgeBle)
        bleLed = findViewById(R.id.ledBle)
        bleStatusText = findViewById(R.id.txtBleStatus)
        bleConnectionText = findViewById(R.id.txtBleConnection)
        currentRpmText = findViewById(R.id.txtCurrentRpm)
        rpmProgress = findViewById(R.id.progressRpm)
        gaugeUnitText = findViewById(R.id.txtGaugeUnit)
        gaugeRangeText = findViewById(R.id.txtGaugeRange)
        peakRpmText = findViewById(R.id.txtPeakRpm)
        coolantTemperatureText = findViewById(R.id.txtCoolantTemp)
        coolantProgress = findViewById(R.id.progressCoolant)
        tpsPercentText = findViewById(R.id.txtTpsPercent)
        tpsProgress = findViewById(R.id.progressTps)
        ignitionLed = findViewById(R.id.ledIgnition)
        ignitionStatusText = findViewById(R.id.txtIgnitionStatus)
        clutchLed = findViewById(R.id.ledClutch)
        clutchStatusText = findViewById(R.id.txtClutchStatus)
        brakeLed = findViewById(R.id.ledBrake)
        brakeStatusText = findViewById(R.id.txtBrakeStatus)
        coolingLed = findViewById(R.id.ledCooling)
        coolingStatusText = findViewById(R.id.txtCoolingStatus)
        ecoButton = findViewById(R.id.btnModeEco)
        ecoLed = findViewById(R.id.ledModeEco)
        ecoText = findViewById(R.id.txtModeEco)
        normalButton = findViewById(R.id.btnModeNormal)
        normalLed = findViewById(R.id.ledModeNormal)
        normalText = findViewById(R.id.txtModeNormal)
        sportButton = findViewById(R.id.btnModeSport)
        sportLed = findViewById(R.id.ledModeSport)
        sportText = findViewById(R.id.txtModeSport)
        cruiseButton = findViewById(R.id.btnModeCruise)
        cruiseLed = findViewById(R.id.ledModeCruise)
        cruiseText = findViewById(R.id.txtModeCruise)
        launchControlLed = findViewById(R.id.ledLaunchControl)
        launchControlBadge = findViewById(R.id.badgeLcReady)
    }

    private fun requiredPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        else -> emptyArray()
    }

    private fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun ensurePermissionsAndConnect() {
        val missing = requiredPermissions().filterNot(::hasPermission)
        if (missing.isNotEmpty()) permissionRequest.launch(missing.toTypedArray()) else connectToPcm()
    }

    @Suppress("MissingPermission")
    private fun connectToPcm() {
        val bt = adapter
        if (bt == null) {
            showStatus("BLUETOOTH INDISPONÍVEL", false)
            return
        }
        if (!bt.isEnabled) {
            showStatus("ATIVE O BLUETOOTH DO CELULAR", false)
            return
        }
        if (socket?.isConnected == true || connecting.get() || searching) return

        showStatus("BUSCANDO PCM-ESP32", false)
        val pairedDevice = runCatching { bt.bondedDevices.firstOrNull { it.name == DEVICE_NAME } }.getOrNull()
        if (pairedDevice != null) {
            connect(pairedDevice)
            return
        }

        try {
            if (!discoveryReceiverRegistered) {
                val filter = IntentFilter().apply {
                    addAction(BluetoothDevice.ACTION_FOUND)
                    addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                }
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(foundReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                else registerReceiver(foundReceiver, filter)
                discoveryReceiverRegistered = true
            }
            searching = bt.startDiscovery()
            if (!searching) showStatus("NÃO ENCONTRADO", false)
        } catch (_: SecurityException) {
            showStatus("PERMISSÃO BLUETOOTH NEGADA", false)
        }
    }

    @Suppress("MissingPermission")
    private fun connect(device: BluetoothDevice) {
        if (!connecting.compareAndSet(false, true)) return
        showStatus("CONECTANDO...", false)
        Thread {
            var newSocket: BluetoothSocket? = null
            try {
                adapter?.cancelDiscovery()
                newSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                newSocket.connect()
                socket = newSocket
                runOnUiThread { setConnected(true) }
                // The ESP32 sends one ASCII telemetry record per line.
                BufferedReader(InputStreamReader(newSocket.inputStream, Charsets.US_ASCII)).use { reader ->
                    while (!Thread.currentThread().isInterrupted) {
                        val line = reader.readLine() ?: break
                        updateTelemetry(line)
                    }
                }
                throw java.io.IOException("Bluetooth desconectado")
            } catch (_: Exception) {
                runCatching { newSocket?.close() }
                if (socket === newSocket) socket = null
                runOnUiThread {
                    setConnected(false)
                    showStatus("DESCONECTADO", false)
                }
            } finally {
                connecting.set(false)
            }
        }.apply { name = "PCM-Bluetooth-SPP"; isDaemon = true }.start()
    }

    private fun updateTelemetry(line: String) {
        val fields = line.split('|').mapNotNull { part ->
            val separator = part.indexOfFirst { it == ':' || it == '=' }
            if (separator <= 0) return@mapNotNull null
            part.substring(0, separator).trim().uppercase() to
                part.substring(separator + 1).trim()
        }.toMap()

        val rpm = fields["RPM"]?.toIntOrNull()
        val tps = fields["TPS"]?.removeSuffix("%")?.trim()?.toFloatOrNull()
        val ect = fields["ECT"]?.removeSuffix("C")?.trim()?.toFloatOrNull()
        if (rpm == null || tps == null || ect == null) return

        fun parseFlag(name: String): Boolean? = fields[name]?.toIntOrNull()?.let { it != 0 }
        val ignitionOn = parseFlag("IGN")
        val clutchPressed = parseFlag("CLU")
        val brakePressed = parseFlag("BRK")
        val coolingActive = parseFlag("COOL")
        val driveMode = fields["MODE"]?.toIntOrNull()
        val launchControlActive = parseFlag("LC")
        val canIgnitionCut = parseFlag("CAN_CUT")
        val cruiseActive = parseFlag("CRUISE")
        val cruiseLimitKmh = fields["CRUISE_KMH"]?.toIntOrNull()
        runOnUiThread {
            latestRpm = rpm
            if (cruiseActive == true && cruiseLimitKmh != null) {
                showCruiseLimit(cruiseLimitKmh)
            } else {
                showRpm(rpm)
            }

            coolantTemperatureText.text = String.format(Locale.US, "%.1f°C", ect)
            coolantProgress.progress = ect.toInt().coerceIn(20, 120)

            tpsPercentText.text = String.format(Locale.US, "%.1f%%", tps)
            tpsProgress.progress = tps.toInt().coerceIn(0, 100)

            updateIgnitionIndicator(ignitionOn, canIgnitionCut)
            updateStateIndicator(
                clutchPressed, clutchLed, clutchStatusText, CLUTCH_AMBER,
                "PRESSIONADA [ON]", "SOLTA [OFF]"
            )
            updateStateIndicator(
                brakePressed, brakeLed, brakeStatusText, BRAKE_RED,
                "PRESSIONADO [ON]", "DESATIVADO [OFF]"
            )
            updateStateIndicator(
                coolingActive, coolingLed, coolingStatusText, COOLING_CYAN,
                "ATIVO [ON]", "DESLIGADO [OFF]"
            )
            updateDriveMode(driveMode, cruiseActive)
            updateLaunchControl(launchControlActive)

            if (rpm > peakRpm) {
                peakRpm = rpm
                peakRpmText.text = "${String.format(Locale.GERMANY, "%,d", peakRpm)} RPM"
            }
        }
    }

    private var latestRpm = 0

    private fun showCruiseLimit(limitKmh: Int) {
        currentRpmText.text = limitKmh.toString()
        gaugeUnitText.text = "CRUISE LIMIT"
        gaugeRangeText.text = "km/h"
        rpmProgress.max = 255
        rpmProgress.setProgressCompat(limitKmh.coerceIn(0, 255), false)
        rpmProgress.setIndicatorColor(CRUISE_BLUE)
    }

    private fun showRpm(rpm: Int) {
        currentRpmText.text = String.format(Locale.GERMANY, "%,d", rpm)
        gaugeUnitText.text = "ENGINE RPM"
        gaugeRangeText.text = "800 - 7000 RPM"
        rpmProgress.max = 7000
        rpmProgress.setProgressCompat(rpm.coerceIn(0, 7000), false)
        rpmProgress.setIndicatorColor(SPORT_RED)
    }

    private fun updateDriveMode(mode: Int?, cruiseActive: Boolean?) {
        val activeColor = when (mode) {
            0 -> ECO_GREEN
            1 -> COOLING_CYAN
            2 -> SPORT_RED
            else -> null
        }
        val buttons = listOf(
            Triple(ecoButton, ecoLed, ecoText),
            Triple(normalButton, normalLed, normalText),
            Triple(sportButton, sportLed, sportText)
        )
        buttons.forEachIndexed { index, (button, led, text) ->
            val active = cruiseActive != true && mode == index && activeColor != null
            val color = when (index) {
                0 -> ECO_GREEN
                1 -> COOLING_CYAN
                else -> SPORT_RED
            }
            val activeBackground = when (index) {
                0 -> 0xFF14231A.toInt()
                1 -> 0xFF122128.toInt()
                else -> 0xFF241416.toInt()
            }
            button.setCardBackgroundColor(if (active) activeBackground else 0xFF13161C.toInt())
            button.setStrokeColor(android.content.res.ColorStateList.valueOf(
                if (active) color else 0xFF232832.toInt()
            ))
            button.strokeWidth = if (active) dp(1.5f) else dp(1f)
            led.setCardBackgroundColor(if (active) color else 0xFF2F3440.toInt())
            led.setStrokeColor(if (active) color and 0x80FFFFFF.toInt() else 0x00000000)
            text.setTextColor(if (active) color else 0xFF6C727F.toInt())
        }

        val cruiseSelected = cruiseActive == true
        cruiseButton.setCardBackgroundColor(if (cruiseSelected) 0xFF12212A.toInt() else 0xFF13161C.toInt())
        cruiseButton.setStrokeColor(android.content.res.ColorStateList.valueOf(
            if (cruiseSelected) CRUISE_BLUE else 0xFF232832.toInt()
        ))
        cruiseButton.strokeWidth = if (cruiseSelected) dp(1.5f) else dp(1f)
        cruiseLed.setCardBackgroundColor(if (cruiseSelected) CRUISE_BLUE else 0xFF2F3440.toInt())
        cruiseLed.setStrokeColor(if (cruiseSelected) CRUISE_BLUE and 0x80FFFFFF.toInt() else 0x00000000)
        cruiseText.setTextColor(if (cruiseSelected) CRUISE_BLUE else 0xFF6C727F.toInt())
    }

    private fun updateIgnitionIndicator(ignitionOn: Boolean?, canIgnitionCut: Boolean?) {
        if (canIgnitionCut == true) {
            ignitionLed.setCardBackgroundColor(MUTED)
            ignitionLed.setStrokeColor(0x00000000)
            ignitionStatusText.text = "CORTADA VIA CAN"
            ignitionStatusText.setTextColor(CAN_CUT_RED)
            return
        }
        updateStateIndicator(
            ignitionOn, ignitionLed, ignitionStatusText, IGNITION_GREEN,
            "LIGADA", "DESLIGADA"
        )
    }

    private fun updateLaunchControl(active: Boolean?) {
        val enabled = active == true
        launchControlLed.setCardBackgroundColor(if (enabled) IGNITION_GREEN else MUTED)
        launchControlLed.setStrokeColor(
            if (enabled) 0x8000E676.toInt() else 0x00000000
        )
        launchControlBadge.text = when (active) {
            true -> "ATIVO"
            false -> "OFF"
            null -> "SEM DADO"
        }
        launchControlBadge.setTextColor(if (enabled) IGNITION_GREEN else MUTED)
        launchControlBadge.setBackgroundColor(if (enabled) 0x1A00E676 else 0x00191919)
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun updateStateIndicator(
        state: Boolean?,
        led: MaterialCardView,
        status: TextView,
        activeColor: Int,
        activeText: String,
        inactiveText: String
    ) {
        if (state == null) {
            led.setCardBackgroundColor(MUTED)
            led.setStrokeColor(0x00000000)
            status.text = "SEM DADO BT"
            status.setTextColor(MUTED)
            return
        }

        led.setCardBackgroundColor(if (state) activeColor else MUTED)
        led.setStrokeColor(if (state) activeColor and 0x80FFFFFF.toInt() else 0x00000000)
        status.text = if (state) activeText else inactiveText
        status.setTextColor(if (state) activeColor else MUTED)
    }

    private fun setConnected(connected: Boolean) {
        bleLed.setCardBackgroundColor(if (connected) CYAN else MUTED)
        bleStatusText.text = "BLUETOOTH"
        bleStatusText.setTextColor(if (connected) CYAN else MUTED)
        bleConnectionText.text = if (connected) "CONECTADO" else "DESCONECTADO"
        bleConnectionText.setTextColor(if (connected) CYAN else MUTED)
        if (!connected) {
            showRpm(latestRpm)
            updateDriveMode(null, false)
            updateLaunchControl(null)
            updateIgnitionIndicator(null, false)
        }
    }

    private fun showStatus(message: String, connected: Boolean) {
        setConnected(connected)
        if (!connected && message != "DESCONECTADO") {
            bleConnectionText.text = message
        }
    }

    @Suppress("MissingPermission")
    private fun stopDiscovery() {
        searching = false
        runCatching { adapter?.cancelDiscovery() }
    }

    override fun onDestroy() {
        stopDiscovery()
        if (discoveryReceiverRegistered) {
            runCatching { unregisterReceiver(foundReceiver) }
            discoveryReceiverRegistered = false
        }
        runCatching { socket?.close() }
        socket = null
        super.onDestroy()
    }
}
