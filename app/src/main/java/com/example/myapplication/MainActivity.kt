package com.example.myapplication

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

// ====================== MAIN ACTIVITY (Client & UI) ======================
class MainActivity : AppCompatActivity() {

    private lateinit var etIP: EditText
    private lateinit var etPort: EditText
    private lateinit var etMessage: EditText
    private lateinit var tvMessages: TextView
    private lateinit var btnConnect: Button
    private lateinit var btnSend: Button

    private var socket: Socket? = null
    private var dataInputStream: DataInputStream? = null
    private var dataOutputStream: DataOutputStream? = null
    private var executorService: ExecutorService = Executors.newCachedThreadPool()
    private var isConnected = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ====== Creează layout programatic ======
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }

        // Câmpuri de intrare
        etIP = EditText(this).apply {
            hint = "Server IP (127.0.0.1 pentru local)"
            setText("127.0.0.1")
        }
        etPort = EditText(this).apply {
            hint = "Port"
            setText("8910")
            inputType = InputType.TYPE_CLASS_NUMBER
        }

        btnConnect = Button(this).apply {
            text = "Connect To Server"
        }

        // Zona de mesaje
        tvMessages = TextView(this).apply {
            setBackgroundColor(Color.LTGRAY)
            setPadding(8, 8, 8, 8)
            setTextColor(Color.BLACK)
            textSize = 14f
            setLines(10)
            movementMethod = ScrollingMovementMethod() // Permite scroll
        }

        etMessage = EditText(this).apply {
            hint = "Enter message"
        }
        btnSend = Button(this).apply {
            text = "Send"
            isEnabled = false
        }

        // LayoutParams pentru tvMessages (ocupa spațiul rămas)
        val tvParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        )

        // Adaugă view-uri în layout
        mainLayout.addView(etIP)
        mainLayout.addView(etPort)
        mainLayout.addView(btnConnect)
        mainLayout.addView(tvMessages, tvParams)
        mainLayout.addView(etMessage)
        mainLayout.addView(btnSend)

        setContentView(mainLayout)

        // ====== Porneste serviciul serverului TCP ======
        val intent = Intent(this, TCPServerService::class.java)
        startService(intent)

        // ====== Listener butoane ======
        btnConnect.setOnClickListener {
            if (!isConnected) connectToServer()
            else disconnectFromServer()
        }
        btnSend.setOnClickListener {
            val msg = etMessage.text.toString().trim()
            if (msg.isNotEmpty()) sendMessage(msg)
            else showToast("Enter a message")
        }
    }

    // ====================== TCP CLIENT METHODS ======================
    private fun connectToServer() {
        val serverIP = etIP.text.toString().trim()
        val portStr = etPort.text.toString().trim()
        val serverPort = portStr.toIntOrNull()
        if (serverIP.isEmpty() || serverPort == null) {
            showToast("Invalid IP or port")
            return
        }

        btnConnect.isEnabled = false
        appendMessage("Connecting to $serverIP:$serverPort...")

        // Conectarea se face pe un thread separat
        executorService.execute {
            try {
                socket = Socket(serverIP, serverPort)
                dataInputStream = DataInputStream(socket!!.getInputStream())
                dataOutputStream = DataOutputStream(socket!!.getOutputStream())
                isConnected = true

                // Revenim pe UI thread pentru a actualiza interfața
                runOnUiThread {
                    appendMessage("✓ Connected successfully!")
                    btnConnect.text = "Disconnect"
                    btnSend.isEnabled = true
                    etIP.isEnabled = false
                    etPort.isEnabled = false
                    btnConnect.isEnabled = true
                }

                // Începem să ascultăm mesajele
                listenForMessages()
            } catch (e: IOException) {
                runOnUiThread {
                    appendMessage("✗ Connection error: ${e.message}")
                    btnConnect.isEnabled = true
                    showToast("Cannot connect to server")
                }
            }
        }
    }

    private fun disconnectFromServer() {
        isConnected = false
        executorService.execute {
            try {
                // Închidem toate resursele
                dataInputStream?.close()
                dataOutputStream?.close()
                socket?.takeIf { !it.isClosed }?.close()
                runOnUiThread {
                    appendMessage("✓ Disconnected")
                    btnConnect.text = "Connect To Server"
                    btnSend.isEnabled = false
                    etIP.isEnabled = true
                    etPort.isEnabled = true
                }
            } catch (_: IOException) {}
        }
    }

    private fun sendMessage(message: String) {
        executorService.execute {
            try {
                if (isConnected && dataOutputStream != null) {
                    dataOutputStream!!.writeUTF(message)
                    dataOutputStream!!.flush()
                    runOnUiThread {
                        appendMessage("📤 You: $message")
                        etMessage.setText("")
                    }
                }
            } catch (e: IOException) {
                // Dacă trimiterea eșuează, presupunem că conexiunea s-a pierdut
                runOnUiThread {
                    appendMessage("✗ Sending error: ${e.message}")
                    showToast("Error sending message")
                }
                isConnected = false
            }
        }
    }

    private fun listenForMessages() {
        executorService.execute {
            // Buclă de ascultare pe thread de fundal
            while (isConnected) {
                try {
                    val msg = dataInputStream?.readUTF()
                    if (!msg.isNullOrEmpty()) {
                        runOnUiThread {
                            appendMessage("📥 Server: $msg")
                        }
                    }
                } catch (e: IOException) {
                    // Eroare la citire (de obicei, deconectare)
                    isConnected = false
                    runOnUiThread {
                        appendMessage("✗ Connection lost: ${e.message}")
                        btnConnect.text = "Connect To Server"
                        btnSend.isEnabled = false
                        etIP.isEnabled = true
                        etPort.isEnabled = true
                    }
                    break
                }
            }
        }
    }

    // Funcții utilitare pentru UI
    private fun appendMessage(text: String) {
        tvMessages.append("$text\n")
        // Scroll la finalul textului
        val scrollAmount = (tvMessages.layout?.getLineTop(tvMessages.lineCount) ?: 0) - tvMessages.height
        if (scrollAmount > 0) tvMessages.scrollTo(0, scrollAmount)
    }

    private fun showToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Curățarea la distrugerea activității
        disconnectFromServer()
        executorService.shutdownNow()
        stopService(Intent(this, TCPServerService::class.java)) // Oprim și serviciul
    }
}
