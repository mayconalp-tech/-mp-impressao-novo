package br.com.mpimpressao

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.UUID
import java.nio.charset.Charset
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private val bluetoothUuid =
        UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private var impressora: BluetoothSocket? = null
    private var pedidoPendente: String? = null
    private lateinit var status: TextView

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
        conectar.setOnClickListener {
            verificarPermissao()
        }

        val teste = Button(this)
        teste.text = "Imprimir teste"
        teste.setOnClickListener {
            imprimirTeste()
        }

        layout.addView(titulo)
        layout.addView(status)
        layout.addView(conectar)
        layout.addView(teste)

        setContentView(layout)

        // Recebe pedido quando o Android abre o app por um link mpimpressao://.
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
            Toast.makeText(this, "O pedido chegou sem texto.", Toast.LENGTH_LONG).show()
            return
        }

        pedidoPendente = texto
        val socket = impressora
        if (socket?.isConnected == true) {
            imprimirPedidoPendente()
        } else {
            status.text = "Pedido recebido. Conecte à MPT-II para imprimir."
            AlertDialog.Builder(this)
                .setTitle("Pedido recebido")
                .setMessage("O pedido chegou ao MP Impressão, mas a impressora não está conectada. Toque em Conectar à MPT-II. Depois da conexão, o pedido será impresso.")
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
        } else {
            status.text = "Permissão Bluetooth não concedida"
        }
    }

    private fun listarImpressoras() {
        try {
            val manager = getSystemService(BLUETOOTH_SERVICE)
                    as BluetoothManager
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

        } catch (e: SecurityException) {
            status.text = "Permissão Bluetooth necessária"
        }
    }

    private fun conectar(device: BluetoothDevice) {
        status.text = "Conectando..."

        thread {
            try {
                impressora?.close()

                val socket = device.createRfcommSocketToServiceRecord(
                    bluetoothUuid
                )

                socket.connect()
                impressora = socket

                runOnUiThread {
                    status.text = "Impressora conectada!"
                    Toast.makeText(
                        this, "Conexão realizada",
                        Toast.LENGTH_SHORT
                    ).show()
                    if (!pedidoPendente.isNullOrBlank()) {
                        imprimirPedidoPendente()
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Não foi possível conectar"
                }
            }
        }
    }

    private fun imprimirTeste() {
        val texto = "MP ESQUINA DO ACAI\nTESTE DE IMPRESSAO\n\n\n"
        enviarParaImpressora(texto, "Teste enviado para impressão")
    }

    private fun imprimirPedidoPendente() {
        val texto = pedidoPendente ?: return
        pedidoPendente = null
        enviarParaImpressora(texto + "\n\n\n", "Pedido enviado para impressão")
    }

    private fun enviarParaImpressora(texto: String, mensagemSucesso: String) {
        thread {
            try {
                val socket = impressora
                    ?: throw Exception("Impressora não conectada")
                if (!socket.isConnected) {
                    throw Exception("Impressora desconectada")
                }

                // Seleciona a tabela PC860 (português) e envia os bytes nessa codificação.
                socket.outputStream.write(byteArrayOf(0x1B, 0x40)) // ESC @: reinicia a impressora
                socket.outputStream.write(byteArrayOf(0x1B, 0x74, 0x03)) // ESC t 3: PC860
                val charsetPc860 = Charset.forName("IBM860")
                socket.outputStream.write(texto.toByteArray(charsetPc860))
                socket.outputStream.flush()

                runOnUiThread {
                    status.text = mensagemSucesso
                    Toast.makeText(this, mensagemSucesso, Toast.LENGTH_SHORT).show()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "Falha ao imprimir. Confira a conexão Bluetooth."
                    Toast.makeText(
                        this,
                        "Não foi possível imprimir. Conecte a impressora novamente.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            impressora?.close()
        } catch (_: Exception) {
        }
    }
}
