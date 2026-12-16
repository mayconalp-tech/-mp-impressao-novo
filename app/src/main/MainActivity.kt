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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.UUID
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val bluetoothUuid = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private var impressora: BluetoothSocket? = null
    private var pedidoPendente: String? = null
    private lateinit var status: TextView
    private lateinit var opcoes: TextView
    private val prefs by lazy { getSharedPreferences("mp_impressao", MODE_PRIVATE) }
    private var idioma = 0 // 0 português, 1 espanhol, 2 inglês
    private var fonte = 0 // A ou B
    private var tamanho = 1 // normal, grande, extra grande
    private var alinhamento = 0 // esquerda ou centro
    private var espacamento = 1 // compacto, normal, amplo
    private var negrito = true
    private var logoUri: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        carregarPreferencias()
        montarTela()
        receberPedido(intent)
    }

    private fun carregarPreferencias() {
        idioma = prefs.getInt("idioma", 0)
        fonte = prefs.getInt("fonte", 0)
        tamanho = prefs.getInt("tamanho", 1)
        alinhamento = prefs.getInt("alinhamento", 0)
        espacamento = prefs.getInt("espacamento", 1)
        negrito = prefs.getBoolean("negrito", true)
        logoUri = prefs.getString("logo", null)
    }

    private fun salvarPreferencias() {
        prefs.edit().putInt("idioma", idioma).putInt("fonte", fonte)
            .putInt("tamanho", tamanho).putInt("alinhamento", alinhamento)
            .putInt("espacamento", espacamento).putBoolean("negrito", negrito)
            .putString("logo", logoUri).apply()
        atualizarResumo()
    }

    private fun montarTela() {
        val rolagem = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 30, 28, 30)
            setBackgroundColor(0xFFF7F3FA.toInt())
        }
        val titulo = TextView(this).apply {
            text = "MP IMPRESSÃO"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(0xFF4B176D.toInt())
            setPadding(0, 8, 0, 18)
        }
        status = TextView(this).apply {
            text = "Impressora não conectada"
            textSize = 16f
            setTextColor(0xFF333333.toInt())
            setPadding(0, 8, 0, 18)
        }
        opcoes = TextView(this).apply { textSize = 14f; setTextColor(0xFF444444.toInt()); setPadding(0, 10, 0, 16) }
        layout.addView(titulo)
        layout.addView(status)
        layout.addView(botao("Conectar à MPT-II") { verificarPermissao() })
        layout.addView(botao("Imprimir teste") { imprimirTeste() })
        layout.addView(botao("Configurações de impressão") { abrirConfiguracoes() })
        layout.addView(opcoes)
        rolagem.addView(layout)
        setContentView(rolagem)
        atualizarResumo()
    }

    private fun botao(texto: String, acao: () -> Unit) = Button(this).apply {
        text = texto
        isAllCaps = false
        setTextColor(0xFFFFFFFF.toInt())
        setBackgroundColor(0xFF4B176D.toInt())
        setOnClickListener { acao() }
    }

    private fun atualizarResumo() {
        if (!::opcoes.isInitialized) return
        val idiomas = arrayOf("Português", "Espanhol", "Inglês")
        val fontes = arrayOf("Fonte A", "Fonte B")
        val tamanhos = arrayOf("Normal", "Grande", "Extra grande")
        val alinhamentos = arrayOf("Esquerda", "Centralizado")
        val espacos = arrayOf("Compacto", "Normal", "Amplo")
        opcoes.text = "Configuração atual\nIdioma: ${idiomas[idioma]}\n${fontes[fonte]} • ${tamanhos[tamanho]}\nAlinhamento: ${alinhamentos[alinhamento]}\nEspaçamento: ${espacos[espacamento]}\nNegrito: ${if (negrito) "Ativado" else "Desativado"}\nLogo da loja: ${if (logoUri == null) "Não selecionada" else "Selecionada"}"
    }

    private fun abrirConfiguracoes() {
        val itens = arrayOf(
            "Idioma do cupom: ${arrayOf("Português", "Espanhol", "Inglês")[idioma]}",
            "Fonte: ${arrayOf("A", "B")[fonte]}",
            "Tamanho: ${arrayOf("Normal", "Grande", "Extra grande")[tamanho]}",
            "Alinhamento: ${arrayOf("Esquerda", "Centralizado")[alinhamento]}",
            "Espaçamento: ${arrayOf("Compacto", "Normal", "Amplo")[espacamento]}",
            "Negrito: ${if (negrito) "Ativado" else "Desativado"}",
            "Escolher logo da loja",
            "Remover logo da loja"
        )
        AlertDialog.Builder(this).setTitle("Configurações de impressão")
            .setItems(itens) { _, pos ->
                when (pos) {
                    0 -> escolher("Idioma", arrayOf("Português", "Espanhol", "Inglês")) { idioma = it }
                    1 -> escolher("Fonte", arrayOf("Fonte A", "Fonte B")) { fonte = it }
                    2 -> escolher("Tamanho", arrayOf("Normal", "Grande", "Extra grande")) { tamanho = it }
                    3 -> escolher("Alinhamento", arrayOf("Esquerda", "Centralizado")) { alinhamento = it }
                    4 -> escolher("Espaçamento", arrayOf("Compacto", "Normal", "Amplo")) { espacamento = it }
                    5 -> { negrito = !negrito; salvarPreferencias(); abrirConfiguracoes() }
                    6 -> escolherLogo()
                    7 -> { logoUri = null; salvarPreferencias(); Toast.makeText(this, "Logo removida", Toast.LENGTH_SHORT).show() }
                }
            }.setNegativeButton("Fechar", null).show()
    }

    private fun escolher(titulo: String, itens: Array<String>, definir: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(titulo).setSingleChoiceItems(itens, when (titulo) {
            "Idioma" -> idioma; "Fonte" -> fonte; "Tamanho" -> tamanho
            "Alinhamento" -> alinhamento; else -> espacamento
        }) { dialog, pos -> definir(pos); salvarPreferencias(); dialog.dismiss(); abrirConfiguracoes() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun escolherLogo() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 201)
    }

    @Deprecated("Compatibilidade com versões Android anteriores")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 201 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            logoUri = uri.toString()
            salvarPreferencias()
            Toast.makeText(this, "Logo da loja selecionada", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receberPedido(intent)
    }

    private fun receberPedido(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        if (uri.scheme != "mpimpressao" || uri.host != "print") return
        val texto = uri.getQueryParameter("text")
        if (texto.isNullOrBlank()) {
            Toast.makeText(this, "O pedido chegou sem texto.", Toast.LENGTH_LONG).show(); return
        }
        pedidoPendente = texto
        if (impressora?.isConnected == true) imprimirPedidoPendente() else {
            status.text = "Pedido recebido. Conecte à MPT-II para imprimir."
            AlertDialog.Builder(this).setTitle("Pedido recebido")
                .setMessage("O pedido chegou ao MP Impressão, mas a impressora não está conectada. Toque em Conectar à MPT-II. Depois da conexão, o pedido será impresso.")
                .setPositiveButton("OK", null).show()
        }
    }

    private fun verificarPermissao() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 100)
        else listarImpressoras()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) listarImpressoras()
        else if (requestCode == 100) status.text = "Permissão Bluetooth não concedida"
    }

    @Suppress("MissingPermission")
    private fun listarImpressoras() {
        try {
            val adapter: BluetoothAdapter? = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
            if (adapter == null || !adapter.isEnabled) { status.text = "Ative o Bluetooth do celular"; return }
            val dispositivos = adapter.bondedDevices.toList()
            if (dispositivos.isEmpty()) { status.text = "Nenhuma impressora pareada"; return }
            val nomes = dispositivos.map { "${it.name ?: "Dispositivo"} - ${it.address}" }.toTypedArray()
            AlertDialog.Builder(this).setTitle("Escolha sua impressora").setItems(nomes) { _, pos -> conectar(dispositivos[pos]) }
                .setNegativeButton("Cancelar", null).show()
        } catch (_: SecurityException) { status.text = "Permissão Bluetooth necessária" }
    }

    @Suppress("MissingPermission")
    private fun conectar(device: BluetoothDevice) {
        status.text = "Conectando..."
        thread {
            try {
                impressora?.close()
                val socket = device.createRfcommSocketToServiceRecord(bluetoothUuid)
                socket.connect(); impressora = socket
                runOnUiThread { status.text = "Impressora conectada!"; Toast.makeText(this, "Conexão realizada", Toast.LENGTH_SHORT).show(); if (!pedidoPendente.isNullOrBlank()) imprimirPedidoPendente() }
            } catch (_: Exception) { runOnUiThread { status.text = "Não foi possível conectar" } }
        }
    }

    private fun imprimirTeste() {
        val amostras = arrayOf("TESTE DE IMPRESSÃO\nAçaí • coração • promoção\nPão • açúcar • café\nÚtil • impressão • João", "PRUEBA DE IMPRESIÓN\nAçaí • corazón • promoción", "PRINT TEST\nOrder • receipt • total")
        enviarParaImpressora(amostras[idioma] + "\n\n\n", "Teste enviado para impressão", true)
    }

    private fun imprimirPedidoPendente() {
        val texto = pedidoPendente ?: return
        pedidoPendente = null
        enviarParaImpressora(texto + "\n\n\n", "Pedido enviado para impressão", false)
    }

    private fun enviarParaImpressora(texto: String, mensagemSucesso: String, teste: Boolean) {
        thread {
            try {
                val socket = impressora ?: throw Exception("Impressora não conectada")
                if (!socket.isConnected) throw Exception("Impressora desconectada")
                val saida = socket.outputStream
                saida.write(byteArrayOf(0x1B, 0x40)) // Reinicia ESC/POS
                saida.write(byteArrayOf(0x1B.toByte(), 0x74.toByte(), (if (idioma == 0) 0x03 else 0x00).toByte())) // PC860 para português
                saida.write(byteArrayOf(0x1B.toByte(), 0x4D.toByte(), fonte.toByte())) // Fonte A/B
                val escala = when (tamanho) { 0 -> 0x00; 1 -> 0x11; else -> 0x22 }
                saida.write(byteArrayOf(0x1D, 0x21, escala.toByte())) // tamanho
                saida.write(byteArrayOf(0x1B.toByte(), 0x61.toByte(), alinhamento.toByte())) // alinhamento
                saida.write(byteArrayOf(0x1B.toByte(), 0x45.toByte(), (if (negrito) 1 else 0).toByte())) // negrito
                if (espacamento == 2) saida.write(byteArrayOf(0x1B.toByte(), 0x33.toByte(), 32.toByte()))
                else if (espacamento == 0) saida.write(byteArrayOf(0x1B.toByte(), 0x33.toByte(), baha()))
                imprimirLogo(saida)
                val codificacao = if (idioma == 0) Charset.forName("IBM860") else Charset.forName("CP437")
                saida.write(texto.toByteArray(codificacao))
                saida.write(byteArrayOf(0x1B, 0x45, 0, 0x1D, 0x21, 0, 0x1B, 0x61, 0))
                saida.flush()
                runOnUiThread { status.text = mensagemSucesso; Toast.makeText(this, mensagemSucesso, Toast.LENGTH_SHORT).show() }
            } catch (_: Exception) {
                runOnUiThread { status.text = "Falha ao imprimir. Confira a conexão Bluetooth."; Toast.makeText(this, "Não foi possível imprimir. Conecte a impressora novamente.", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun baha(): Byte = 24

    private fun imprimirLogo(saida: java.io.OutputStream) {
        val uri = logoUri?.let { Uri.parse(it) } ?: return
        try {
            val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return
            val largura = 384
            val altura = (bitmap.height * (largura.toFloat() / bitmap.width)).toInt().coerceAtMost(240)
            val reduzida = Bitmap.createScaledBitmap(bitmap, largura, altura, true)
            val bytesPorLinha = (largura + 7) / 8
            val dados = ByteArrayOutputStream()
            for (y in 0 until altura) for (bx in 0 until bytesPorLinha) {
                var valor = 0
                for (bit in 0..7) {
                    val x = bx * 8 + bit
                    if (x < largura) {
                        val pixel = reduzida.getPixel(x, y)
                        val cinza = (android.graphics.Color.red(pixel) * 299 + android.graphics.Color.green(pixel) * 587 + android.graphics.Color.blue(pixel) * 114) / 1000
                        if (cinza < 160) valor = valor or (1 shl (7 - bit))
                    }
                }
                dados.write(valor)
            }
            val nL = bytesPorLinha and 0xFF; val nH = (bytesPorLinha shr 8) and 0xFF
            val aL = altura and 0xFF; val aH = (altura shr 8) and 0xFF
            saida.write(byteArrayOf(0x1D, 0x76, 0x30, 0, nL.toByte(), nH.toByte(), aL.toByte(), aH.toByte()))
            saida.write(dados.toByteArray()); saida.write(byteArrayOf(10))
        } catch (_: Exception) { runOnUiThread { Toast.makeText(this, "Não foi possível imprimir a logo selecionada.", Toast.LENGTH_SHORT).show() } }
    }

    override fun onDestroy() {
        try { impressora?.close() } catch (_: Exception) { }
        super.onDestroy()
    }
}
