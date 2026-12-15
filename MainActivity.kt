package br.com.mpimpressao

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.util.UUID
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val sppUuid: UUID =
        UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private var printerSocket: BluetoothSocket? = null
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 32)
        }

        val title = TextView(this).apply {
            text = "MP IMPRESSÃO"
            textSize = 26f
        }

        statusText = TextView(this).apply {
            text = "Impressora não conectada"
            textSize = 17f
            setPadding(0, 28, 0, 28)
        }

        val connectButton = Button(this).apply {
            text = "Selecionar impressora Bluetooth"
            setOnClickListener { requestBluetoothPermissionAndList() }
        }

        val testButton = Button(this).apply {
            text = "Imprimir teste"
            setOnClickListener { printTest() }
        }

        layout.addView(title)
        layout.addView(statusText)
        layout.addView(connectButton)
        layout.addView(testButton)
        setContentView(layout)
    }

    private fun requestBluetoothPermissionAndList() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 200)
        } else {
            listPairedDevices()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 200 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            listPairedDevices()
        } else if (requestCode == 200) {
            statusText.text = "Permissão Bluetooth não concedida."
        }
    }

    @Suppress("MissingPermission")
    private fun listPairedDevices() {
        try {
            val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
            val adapter: BluetoothAdapter? = manager.adapter

            if (adapter == null) {
                statusText.text = "Este celular não possui Bluetooth."
                return
            }
            if (!adapter.isEnabled) {
                statusText.text = "Ative o Bluetooth do celular."
                return
            }

            val devices = adapter.bondedDevices.toList()
            if (devices.isEmpty()) {
                statusText.text = "Nenhum dispositivo pareado. Pareie a MPT-II nas configurações do celular."
                return
            }

            val labels = devices.map { device ->
                "${device.name ?: "Dispositivo"}\n${device.address}"
            }.toTypedArray()

            AlertDialog.Builder(this)
                .setTitle("Escolha a impressora")
                .setItems(labels) { _, index -> connectToDevice(devices[index]) }
                .setNegativeButton("Cancelar", null)
                .show()
        } catch (e: SecurityException) {
            statusText.text = "O Android não liberou o acesso ao Bluetooth."
        }
    }

    @Suppress("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice) {
        statusText.text = "Conectando à impressora..."
        thread {
            try {
                printerSocket?.close()
                val socket = device.createRfcommSocketToServiceRecord(sppUuid)
                socket.connect()
                printerSocket = socket
                runOnUiThread {
                    statusText.text = "Conectada: ${device.name ?: "MPT-II"}"
                    Toast.makeText(this, "Impressora conectada!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Falha na conexão. Confira se a MPT-II está ligada e pareada."
                }
            }
        }
    }

    private fun printTest() {
        thread {
            try {
                val socket = printerSocket ?: throw IOException("Sem conexão")
                // Teste inicial ASCII. A etapa seguinte tratará acentos e a página de códigos.
                val bytes = byteArrayOf(
                    0x1B, 0x40,
                    *"MP ESQUINA DO ACAI\n".toByteArray(Charsets.US_ASCII),
                    *"TESTE DE IMPRESSAO\n\n\n".toByteArray(Charsets.US_ASCII)
                )
                socket.outputStream.write(bytes)
                socket.outputStream.flush()
                runOnUiThread { statusText.text = "Teste enviado para a impressora." }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Não foi possível imprimir. Conecte a impressora primeiro."
                }
            }
        }
    }

    override fun onDestroy() {
        try {
            printerSocket?.close()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
