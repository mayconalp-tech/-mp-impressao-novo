
package br.com.mpimpressao

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.UUID
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private val uuid = UUID.fromString(
        "00001101-0000-1000-8000-00805F9B34FB"
    )

    private var socket: BluetoothSocket? = null
    private lateinit var status: TextView
    private var pedidoPendente: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(35, 45, 35, 35)

        val titulo = TextView(this)
        titulo.text = "MP IMPRESSÃO"
        titulo.textSize = 26f

        status = TextView(this)
        status.text = "Impressora não conectada"
        status.textSize = 17f

        val conectar = Button(this)
        conectar.text = "Conectar à MPT-II"
        conectar.setOnClickListener { verificarPermissao() }

        val teste = Button(this)
        teste.text = "Imprimir teste"
        teste.setOnClickListener { imprimirTeste() }

        layout.addView(titulo)
        layout.addView(status)
        layout.addView(conectar)
        layout.addView(teste)

        setContentView(layout)

        receberPedido(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receberPedido(intent)
    }

    private fun receberPedido(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return

        val uri: Uri = intent.data ?: return
        if (uri.scheme != "mpimpressao" || uri.host != "print") return

        val texto = uri.getQueryParameter("text")

        if (texto.isNullOrBlank()) {
            AlertDialog.Builder(this)
                .setMessage("O pedido recebido está vazio.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        pedidoPendente = texto

        if (socket?.isConnected == true) {
            imprimirPedidoPendente()
        } else {
            AlertDialog.Builder(this)
                .setTitle("Impressora não conectada")
                .setMessage(
                    "Conecte à MPT-II e depois solicite a impressão novamente pelo pedido no painel."
                )
                .setPositiveButton("OK", null)
                .show()
        }
    }

    private fun verificarPermissao() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 100
            )
        } else {
            listarImpressoras()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )

        if (requestCode == 100 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            listarImpressoras()
        }
    }

    @Suppress("MissingPermission")
    private fun listarImpressoras() {
        try {
            val manager =
                getSystemService(BLUETOOTH_SERVICE) as BluetoothManager

            val adapter: BluetoothAdapter? = manager.adapter

            if (adapter == null || !adapter.isEnabled) {
                status.text = "Ative o Bluetooth do celular"
                return
            }

            val dispositivos = adapter.bondedDevices.toList()

            if (dispositivos.isEmpty()) {
                status.text = "Nenhuma impressora pareada"
                return
            }

            val nomes = dispositivos.map {
                "${it.name ?: "Dispositivo"} - ${it.address}"
            }.toTypedArray()

            AlertDialog.Builder(this)
                .setTitle("Escolha sua impressora")
                .setItems(nomes) { _, posicao ->
                    conectar(dispositivos[posicao])
                }
                .show()

        } catch (e: Exception) {
            status.text = "Erro ao acessar Bluetooth"
        }
    }

    @Suppress("MissingPermission")
    private fun conectar(device: BluetoothDevice) {
        status.text = "Conectando..."

        thread {
            try {
                socket?.close()

                val novoSocket =
                    device.createRfcommSocketToServiceRecord(uuid)

                novoSocket.connect()
                socket = novoSocket

                runOnUiThread {
                    status.text = "Impressora conectada!"
                }

            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Falha na conexão"
                }
            }
        }
    }

    private fun imprimirTeste() {
        enviarParaImpressora(
            "MP ESQUINA DO ACAI\nTESTE DE IMPRESSAO\n\n\n"
        )
    }

    private fun imprimirPedidoPendente() {
        val texto = pedidoPendente ?: return
        pedidoPendente = null
        enviarParaImpressora(texto)
    }

    private fun enviarParaImpressora(texto: String) {
        thread {
            try {
                val impressora = socket
                    ?: throw Exception("Impressora não conectada")

                if (!impressora.isConnected) {
                    throw Exception("Impressora desconectada")
                }

                impressora.outputStream.write(
                    texto.toByteArray(Charsets.UTF_8)
                )
                impressora.outputStream.write(
                    byteArrayOf(10, 10, 10)
                )
                impressora.outputStream.flush()

                runOnUiThread {
                    status.text = "Impressão enviada!"
                }

            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Erro ao imprimir: ${e.message}"
                    AlertDialog.Builder(this)
                        .setMessage("Não foi possível imprimir o pedido.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    override fun onDestroy() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
